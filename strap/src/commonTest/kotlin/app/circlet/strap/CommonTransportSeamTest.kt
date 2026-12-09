@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package app.circlet.strap

import app.circlet.core.Activity
import app.circlet.core.DoubleTapAction
import app.circlet.core.DoubleTapPolicy
import app.circlet.core.FoundStrap
import app.circlet.core.Haptic
import app.circlet.core.LinkState
import app.circlet.core.ManualTimeSource
import app.circlet.core.Outcome
import app.circlet.core.RawRecord
import app.circlet.core.Sample
import app.circlet.core.SampleSink
import app.circlet.core.SleepStageEstimate
import app.circlet.core.StrapAlarm
import app.circlet.core.StrapEvent
import app.circlet.core.StrapEventSink
import app.circlet.core.StrapGeneration
import app.circlet.core.StrapPorts
import app.circlet.core.StrapPrefs
import app.circlet.core.StrapState
import app.circlet.core.WorkoutStore
import app.circlet.protocol.BandProfile
import app.circlet.protocol.FrameReassembler
import app.circlet.protocol.Frames
import app.circlet.strap.link.BondStatus
import app.circlet.strap.link.ConnectStatus
import app.circlet.strap.link.ConnectionEvent
import app.circlet.strap.link.DEFAULT_MAX_WRITE_LENGTH
import app.circlet.strap.link.GattNotice
import app.circlet.strap.link.GattOperationQueue
import app.circlet.strap.link.GattTransport
import app.circlet.strap.link.NotifyRole
import app.circlet.strap.link.StrapLink
import app.circlet.strap.wire.Harmful
import app.circlet.strap.wire.ProtocolWire
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone

/**
 * Platform-neutral tests exercising the common transport seam (`GattTransport` -> `StrapLink` -> `ProtocolWire`)
 * without any Android or iOS platform dependencies.
 */
class CommonTransportSeamTest {
    private val now = Instant.fromEpochSeconds(1_787_822_694L)
    private val token = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x78)

    @Test
    fun gen4SyncCommitsBatchToDbBeforeWritingAckAndNeverAcksComplete() = runTest {
        val timeline = mutableListOf<String>()
        val commitGate = CompletableDeferred<Unit>()
        val sink = object : SampleSink {
            override suspend fun commit(samples: List<Sample>, rawRecords: List<RawRecord>) {
                timeline += "commit-start"
                commitGate.await()
                timeline += "commit-done:${rawRecords.size}"
            }
        }
        val transport = CommonFakeTransport(StrapGeneration.GEN4).apply {
            onWrite = { frame ->
                val op = opcodeOf(frame)
                if (op == 0x17) timeline += "ack-written"
            }
        }
        val link = buildLink(transport, sink)
        runCurrent()

        assertTrue(link.pair(FoundStrap("IOS-UUID-0001", "WHOOP 4.0", -52, StrapGeneration.GEN4)) is Outcome.Ok)
        runCurrent()

        // Emit START, one raw record, and END while DB commit is suspended.
        transport.emit(NotifyRole.DATA, metaFrame(BandProfile.Gen4, kind = 1))
        transport.emit(NotifyRole.DATA, Frames.wrap(byteArrayOf(0x2F, 0x01), BandProfile.Gen4))
        transport.emit(NotifyRole.DATA, metaFrame(BandProfile.Gen4, kind = 2, token = token))
        runCurrent()

        // Commit has started, MUST NOT have sent ACK yet.
        assertEquals(listOf("commit-start"), timeline)
        assertEquals(0, transport.writes.count { opcodeOf(it) == 0x17 })

        // Release DB commit; ACK must follow strictly after commit completes.
        commitGate.complete(Unit)
        runCurrent()

        assertEquals(listOf("commit-start", "commit-done:1", "ack-written"), timeline)
        val ackFrame = transport.writes.single { opcodeOf(it) == 0x17 }
        val ackInner = innerOf(ackFrame)
        assertEquals(1, ackInner[3].toInt() and 0xFF)
        assertContentEquals(token, ackInner.copyOfRange(4, 12))

        // COMPLETE must never be acknowledged.
        transport.emit(NotifyRole.DATA, metaFrame(BandProfile.Gen4, kind = 3))
        runCurrent()
        assertEquals(1, transport.writes.count { opcodeOf(it) == 0x17 })
    }

    @Test
    fun gen5SyncCommitsBatchBeforeAckOverCommonTransportSeam() = runTest {
        val timeline = mutableListOf<String>()
        val commitGate = CompletableDeferred<Unit>()
        val sink = object : SampleSink {
            override suspend fun commit(samples: List<Sample>, rawRecords: List<RawRecord>) {
                timeline += "commit-start"
                commitGate.await()
                timeline += "commit-done:${rawRecords.size}"
            }
        }
        val transport = CommonFakeTransport(StrapGeneration.GEN5)
        transport.onWrite = { frame ->
            val op = opcodeOf(frame)
            when (op) {
                0x91 -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, gen5HelloBody(now)))
                0x8D -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, byteArrayOf(1, 0, 5, 87, 72, 79, 79, 80)))
                0x17 -> timeline += "ack-written"
            }
        }
        val prefs = CommonMemoryPrefs()
        val link = buildLink(transport, sink, prefs)
        runCurrent()

        assertTrue(link.pair(FoundStrap("IOS-UUID-GEN5", "WHOOP 5.0", -48)) is Outcome.Ok)
        runCurrent()
        assertEquals(StrapGeneration.GEN5, prefs.generation)
        assertEquals(StrapGeneration.GEN5, link.state.value.generation)

        // Gen 5 requires START and burst packet count match in END[9:13].
        transport.emit(NotifyRole.DATA, metaFrame(BandProfile.Gen5, kind = 1))
        transport.emit(NotifyRole.DATA, Frames.wrap(byteArrayOf(0x2F, 18), BandProfile.Gen5))
        transport.emit(NotifyRole.DATA, metaFrame(BandProfile.Gen5, kind = 2, token = token, expectedCount = 1))
        runCurrent()

        assertEquals(listOf("commit-start"), timeline)
        assertEquals(0, transport.writes.count { opcodeOf(it) == 0x17 })

        commitGate.complete(Unit)
        runCurrent()

        assertEquals(listOf("commit-start", "commit-done:1", "ack-written"), timeline)
        val ackInner = innerOf(transport.writes.single { opcodeOf(it) == 0x17 })
        assertEquals(1, ackInner[3].toInt() and 0xFF)
        assertContentEquals(token, ackInner.copyOfRange(4, 12))
    }

    @Test
    fun forbiddenCommandsAreRejectedOnBothGenerationsAndNeverEmittedByCommonApi() = runTest {
        // Explicit check against AGENTS.md rule 3 safety list.
        val requiredForbidden = setOf(
            0x19, // FORCE_TRIM
            0x99, // TOGGLE_PERSISTENT_R20
            0x9A, // TOGGLE_PERSISTENT_R21
            0x78, // SET_FF_VALUE
            0x77, // SET_DEVICE_CONFIG_VALUE
            0x6B, // ENABLE_OPTICAL_DATA
            0x1D, // REBOOT_STRAP
            0x20, // POWER_CYCLE_STRAP
            0x2D, // ENTER_BLE_DFU
            0x24, 0x25, 0x26, 0x53, 0x8E, 0x8F, 0x90, // firmware commands
            0x9B, 0x9C, 0x9D, 0x9E, 0x9F, // certificate/unlock commands
        )
        assertTrue(Harmful.OPCODES.containsAll(requiredForbidden))

        for (generation in StrapGeneration.entries) {
            val wire = ProtocolWire(generation)
            for (opcode in Harmful.OPCODES) {
                val frame = Frames.wrap(byteArrayOf(0x23, 0x01, opcode.toByte(), 0x00), wire.profile)
                assertFailsWith<IllegalStateException>("Expected opcode 0x${opcode.toString(16)} to be refused") {
                    wire.vetted(frame)
                }
            }
        }

        // Exercise every public StrapController / AlarmRadio command over the common seam.
        for (generation in StrapGeneration.entries) {
            val transport = CommonFakeTransport(generation)
            if (generation == StrapGeneration.GEN5) {
                transport.onWrite = { frame ->
                    when (opcodeOf(frame)) {
                        0x91 -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, gen5HelloBody(now)))
                        0x0A -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, byteArrayOf(1)))
                        0x8D -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, byteArrayOf(1, 0, 5, 87, 72, 79, 79, 80)))
                    }
                }
            }
            val link = buildLink(transport)
            runCurrent()
            assertTrue(link.pair(FoundStrap("STRAP-$generation", "WHOOP", -50, generation)) is Outcome.Ok)
            assertEquals(LinkState.CONNECTED, link.state.value.link)
            assertTrue(link.buzz(Haptic.TEST) is Outcome.Ok)
            assertTrue(link.buzz(Haptic.FIND) is Outcome.Ok)
            assertTrue(link.setBroadcast(true) is Outcome.Ok)
            assertTrue(link.rename("Circlet") is Outcome.Ok)
            assertTrue(link.arm(now + 3_600.seconds) is Outcome.Ok)
            assertTrue(link.disarm() is Outcome.Ok)
            assertTrue(link.stop() is Outcome.Ok)
            assertTrue(link.setLiveHeartRate(true) is Outcome.Ok)
            assertTrue(link.setLiveHeartRate(false) is Outcome.Ok)

            val sentOpcodes = transport.writes.map(::opcodeOf)
            assertTrue(sentOpcodes.isNotEmpty())
            assertTrue(sentOpcodes.none { it in Harmful.OPCODES })
        }
    }

    @Test
    fun cancellingPairingBeforeItIsSavedDropsTheLink() = runTest {
        val transport = CommonFakeTransport(StrapGeneration.GEN5)
        val prefs = CommonMemoryPrefs()
        val link = buildLink(transport, prefs = prefs)
        runCurrent()

        // Gen 5 waits 600 ms after discovery with no GATT operation pending.
        val pairing = launch { link.pair(FoundStrap("IOS-UUID-GEN5", "WHOOP 5.0", -48)) }
        runCurrent()
        assertEquals(0, transport.disconnects)

        pairing.cancel()
        pairing.join()

        assertEquals(1, transport.disconnects)
        assertEquals(null, prefs.address)
    }

    @Test
    fun dropWhileSavingFirstPairingReconnectsInsteadOfPublishingConnected() = runTest {
        val transport = CommonFakeTransport(StrapGeneration.GEN5)
        transport.onWrite = { frame ->
            when (opcodeOf(frame)) {
                0x91 -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, gen5HelloBody(now)))
                0x8D -> transport.emit(NotifyRole.COMMANDS, gen5Reply(frame, byteArrayOf(1, 0, 5, 87, 72, 79, 79, 80)))
            }
        }
        val saveGate = CompletableDeferred<Unit>()
        val prefs = CommonMemoryPrefs().apply { addressGate = saveGate }
        val link = buildLink(transport, prefs = prefs)
        runCurrent()

        val pairing = async { link.pair(FoundStrap("IOS-UUID-GEN5", "WHOOP 5.0", -48)) }
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(prefs.saving)

        transport.drop()
        runCurrent()
        saveGate.complete(Unit)
        runCurrent()

        assertTrue(pairing.await() is Outcome.Ok)
        assertEquals(LinkState.RECONNECTING, link.state.value.link)
    }

    @Test
    fun transportDefaultWriteWithoutResponseAndMaxWriteLengthWorkInCommon() = runTest {
        val transport = CommonFakeTransport(StrapGeneration.GEN4)
        assertEquals(DEFAULT_MAX_WRITE_LENGTH, transport.maxWriteLength(withResponse = true))
        assertEquals(DEFAULT_MAX_WRITE_LENGTH, transport.maxWriteLength(withResponse = false))
        val payload = Frames.wrap(byteArrayOf(0x23, 0xA0.toByte(), 0x1A), BandProfile.Gen4)
        transport.writeWithoutResponse(payload)
        assertEquals(1, transport.writes.size)
        assertContentEquals(payload, transport.writes.single())
    }

    private fun kotlinx.coroutines.test.TestScope.buildLink(
        transport: CommonFakeTransport,
        sink: SampleSink = object : SampleSink {
            override suspend fun commit(samples: List<Sample>, rawRecords: List<RawRecord>) = Unit
        },
        prefs: CommonMemoryPrefs = CommonMemoryPrefs(),
    ): StrapLink = StrapLink(
        transport = transport,
        queue = GattOperationQueue(2.seconds),
        ports = StrapPorts(
            samples = sink,
            events = object : StrapEventSink {
                override suspend fun record(event: StrapEvent) = Unit
            },
            prefs = prefs,
            workouts = object : WorkoutStore {
                override suspend fun insert(activity: Activity) = Unit
                override suspend fun update(activity: Activity) = Unit
                override suspend fun delete(id: String) = Unit
                override suspend fun get(id: String): Activity? = null
            },
            sleepStage = SleepStageEstimate.UNKNOWN,
            doubleTap = DoubleTapPolicy { DoubleTapAction.MARK_MOMENT },
        ),
        time = ManualTimeSource(now, TimeZone.UTC),
        scope = backgroundScope,
        host = object : StrapHost {
            override fun onPaired(address: String, askToAssociate: Boolean) = Unit
            override fun onForgotten() = Unit
            override fun notify(state: StrapState) = Unit
        },
        sleep = { kotlinx.coroutines.delay(it) },
    )

    private class CommonMemoryPrefs : StrapPrefs {
        var address: String? = null
        var name: String? = null
        var synced: Instant? = null
        var generation: StrapGeneration? = null
        var stored: List<StrapAlarm> = emptyList()
        var addressGate: CompletableDeferred<Unit>? = null
        var saving = false

        override suspend fun pairedGeneration(): StrapGeneration? = generation
        override suspend fun setPairedGeneration(generation: StrapGeneration?) { this.generation = generation }
        override suspend fun pairedAddress(): String? = address
        override suspend fun setPairedAddress(address: String?) {
            saving = true
            addressGate?.await()
            this.address = address
        }
        override suspend fun strapName(): String? = name
        override suspend fun setStrapName(name: String?) { this.name = name }
        override suspend fun lastSync(): Instant? = synced
        override suspend fun setLastSync(at: Instant?) { synced = at }
        override suspend fun alarms(): List<StrapAlarm> = stored
        override suspend fun setAlarms(alarms: List<StrapAlarm>) { stored = alarms }
    }

    private class CommonFakeTransport(
        override var strapGeneration: StrapGeneration,
    ) : GattTransport {
        override var connectionGeneration: Long = 0
            private set

        private val noteFlow = MutableSharedFlow<GattNotice>(extraBufferCapacity = 64)
        private val eventFlow = MutableSharedFlow<ConnectionEvent>(extraBufferCapacity = 16)
        private val hitFlow = MutableSharedFlow<FoundStrap>(extraBufferCapacity = 16)

        override val notifications: Flow<GattNotice> = noteFlow
        override val connections: Flow<ConnectionEvent> = eventFlow
        override val scanHits: Flow<FoundStrap> = hitFlow

        val writes = mutableListOf<ByteArray>()
        var onWrite: suspend (ByteArray) -> Unit = {}
        var disconnects = 0

        fun emit(role: NotifyRole, frame: ByteArray) {
            check(noteFlow.tryEmit(GattNotice(role, frame, connectionGeneration)))
        }

        fun drop() {
            check(eventFlow.tryEmit(ConnectionEvent.Down(19)))
        }

        override fun bluetoothEnabled(): Boolean = true
        override fun hasScanPermission(): Boolean = true
        override fun hasConnectPermission(): Boolean = true
        override suspend fun startScan() = Unit
        override suspend fun stopScan() = Unit
        override suspend fun connect(address: String, autoConnect: Boolean): ConnectStatus {
            connectionGeneration++
            return ConnectStatus.Up
        }
        override suspend fun disconnect() {
            disconnects++
        }
        override suspend fun requestMtu(mtu: Int) = Unit
        override suspend fun discover(): Boolean = true
        override suspend fun subscribe(role: NotifyRole) = Unit
        override suspend fun write(frame: ByteArray) {
            writes += frame.copyOf()
            onWrite(frame)
        }
        override fun bonded(address: String): Boolean = true
        override suspend fun bond(address: String): BondStatus = BondStatus.BONDED
    }

    private fun innerOf(frame: ByteArray): ByteArray =
        FrameReassembler(if (frame[1] == 1.toByte()) BandProfile.Gen5 else BandProfile.Gen4).feed(frame).single()

    private fun opcodeOf(frame: ByteArray): Int = innerOf(frame)[2].toInt() and 0xFF

    private fun metaFrame(
        profile: BandProfile,
        kind: Int,
        token: ByteArray = ByteArray(8),
        expectedCount: Long? = null,
    ): ByteArray {
        val inner = ByteArray(21)
        inner[0] = 0x31
        inner[2] = kind.toByte()
        if (expectedCount != null) putU32Le(inner, 9, expectedCount)
        if (kind == 2) token.copyInto(inner, 13)
        return Frames.wrap(inner, profile)
    }

    private fun gen5Reply(requestFrame: ByteArray, body: ByteArray, result: Int = 1): ByteArray {
        val req = innerOf(requestFrame)
        val inner = byteArrayOf(0x24, 0, req[2], req[1], result.toByte()) + body
        return Frames.wrap(inner, BandProfile.Gen5)
    }

    private fun gen5HelloBody(clock: Instant): ByteArray = ByteArray(104).also { body ->
        body[0] = 1
        putU32Le(body, 1, 900)
        putU32Le(body, 6, clock.epochSeconds)
        "5AM0000000".encodeToByteArray().copyInto(body, 14)
        body[91] = 50
        body[92] = 41
        body[93] = 1
    }

    private fun putU32Le(into: ByteArray, offset: Int, value: Long) {
        into[offset] = (value and 0xFF).toByte()
        into[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        into[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        into[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
