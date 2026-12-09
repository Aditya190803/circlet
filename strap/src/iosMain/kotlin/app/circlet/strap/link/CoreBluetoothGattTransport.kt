package app.circlet.strap.link

import app.circlet.core.FoundStrap
import app.circlet.core.StrapGeneration
import app.circlet.strap.diag.SyncRecorder
import app.circlet.strap.wire.StrapUuids
import kotlin.concurrent.Volatile
import kotlin.coroutines.coroutineContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBAdvertisementDataLocalNameKey
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCentralManagerOptionRestoreIdentifierKey
import platform.CoreBluetooth.CBCentralManagerOptionShowPowerAlertKey
import platform.CoreBluetooth.CBCentralManagerRestoredStatePeripheralsKey
import platform.CoreBluetooth.CBCentralManagerRestoredStateScanServicesKey
import platform.CoreBluetooth.CBCentralManagerScanOptionAllowDuplicatesKey
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBCharacteristicWriteWithoutResponse
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationNotDetermined
import platform.CoreBluetooth.CBManagerState
import platform.CoreBluetooth.CBManagerStatePoweredOff
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBManagerStateResetting
import platform.CoreBluetooth.CBManagerStateUnauthorized
import platform.CoreBluetooth.CBManagerStateUnknown
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralStateConnected
import platform.CoreBluetooth.CBPeripheralStateConnecting
import platform.CoreBluetooth.CBPeripheralStateDisconnected
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.Foundation.dataWithBytes
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy

/**
 * CoreBluetooth implementation of [GattTransport] for iOS.
 *
 * Threading and lifetime constraints:
 * - All CoreBluetooth delegate callbacks and all CBCentralManager / CBPeripheral API calls run on
 *   a single dedicated serial GCD queue ([bleQueue]). Serializing on a background queue keeps
 *   high-rate 1 Hz history bursts off the iOS UI thread while avoiding data races on mutable state.
 * - [centralDelegate] and [peripheralDelegate] are NSObject subclasses held strongly as properties
 *   because CoreBluetooth stores delegates via weak Objective-C references.
 * - [activePeripheral], [discoveredPeripherals], and [restoredPeripherals] are strongly retained
 *   because `CBCentralManager` does not retain peripherals passed to `connectPeripheral`.
 * - State restoration uses [CBCentralManagerOptionRestoreIdentifierKey]; restored peripherals
 *   delivered in `willRestoreState` are adopted once by [connect] without tearing down their link.
 *   [reconcileRestored] cancels restored links to a strap that is not the persisted pairing.
 * - A cancelled connection reports didDisconnect / didFailToConnect asynchronously. [connect] waits
 *   for that terminal callback before reusing the peripheral, so it cannot end the next attempt.
 * - Synchronous status queries ([bluetoothEnabled], [strapGeneration], [connectionGeneration],
 *   [maxWriteLength]) read `@Volatile` snapshots updated on [bleQueue].
 */
@OptIn(ExperimentalUuidApi::class, ExperimentalForeignApi::class)
internal class CoreBluetoothGattTransport(
    restoreIdentifier: String = DEFAULT_RESTORE_IDENTIFIER,
    private val diag: SyncRecorder = SyncRecorder.None,
) : GattTransport {
    // Dedicated serial GCD queue (null attributes == DISPATCH_QUEUE_SERIAL).
    private val bleQueue = dispatch_queue_create("app.circlet.strap.ble", null)

    private val hits = MutableSharedFlow<FoundStrap>(extraBufferCapacity = 32)
    private val connectionEvents = MutableSharedFlow<ConnectionEvent>(extraBufferCapacity = 16)
    private val notices = Channel<GattNotice>(Channel.UNLIMITED)

    override val scanHits: Flow<FoundStrap> = hits
    override val connections: Flow<ConnectionEvent> = connectionEvents
    override val notifications: Flow<GattNotice> = notices.receiveAsFlow()

    @Volatile
    override var strapGeneration: StrapGeneration = StrapGeneration.GEN4
        private set

    @Volatile
    override var connectionGeneration: Long = 0
        private set

    @Volatile
    private var centralState: CBManagerState = CBManagerStateUnknown

    @Volatile
    private var maxWriteWithResponse: Int = DEFAULT_MAX_WRITE_LENGTH

    @Volatile
    private var maxWriteWithoutResponse: Int = DEFAULT_MAX_WRITE_LENGTH

    // All mutable fields below are accessed exclusively on [bleQueue].
    private val discoveredPeripherals = mutableMapOf<String, CBPeripheral>()
    private val restoredPeripherals = mutableMapOf<String, CBPeripheral>()
    private val characteristics = mutableMapOf<String, CBCharacteristic>()
    private var activePeripheral: CBPeripheral? = null
    private val attempts = LinkAttempts()
    private val closing = mutableMapOf<String, CompletableDeferred<Unit>>()
    private var scanRequested = false
    private var restoredScan = false
    private var pairingKnown = false
    private var pairedAddress: String? = null
    private var wasUp = false
    private var lastReportedPoweredOn: Boolean? = null
    private var stateSettledWaiter: CompletableDeferred<CBManagerState>? = null
    private var connectWaiter: CompletableDeferred<ConnectStatus>? = null
    private var pendingServices: CancellableContinuation<NSError?>? = null
    private var pendingCharacteristics: CancellableContinuation<NSError?>? = null
    private var pendingNotifyCharUuid: String? = null
    private var pendingNotify: CancellableContinuation<NSError?>? = null
    private var pendingWriteCharUuid: String? = null
    private var pendingWrite: CancellableContinuation<NSError?>? = null
    private var pendingWriteReady: CancellableContinuation<Unit>? = null

    private val serviceCbuuids: List<CBUUID> = StrapUuids.SERVICES.map { it.toCbuuid() }

    // Strongly held NSObject delegates; CoreBluetooth holds weak references to them.
    private val centralDelegate = CentralDelegate()
    private val peripheralDelegate = PeripheralDelegate()

    private val central: CBCentralManager = CBCentralManager(
        delegate = centralDelegate,
        queue = bleQueue,
        options = mapOf<Any?, Any?>(
            CBCentralManagerOptionRestoreIdentifierKey to restoreIdentifier,
            CBCentralManagerOptionShowPowerAlertKey to false,
        ),
    )

    override fun bluetoothEnabled(): Boolean = centralState == CBManagerStatePoweredOn

    // iOS grants Bluetooth per-app (no scan/connect split). NotDetermined returns true so the
    // first scan or connect lets CoreBluetooth present the system Bluetooth permission sheet.
    override fun hasScanPermission(): Boolean = bluetoothAuthorized()

    override fun hasConnectPermission(): Boolean = bluetoothAuthorized()

    private fun bluetoothAuthorized(): Boolean {
        val auth = CBManager.authorization
        return auth == CBManagerAuthorizationAllowedAlways ||
            auth == CBManagerAuthorizationNotDetermined
    }

    override suspend fun startScan() {
        val state = awaitSettledState()
        check(state == CBManagerStatePoweredOn) { "Bluetooth is off" }
        onBleQueue {
            scanRequested = true
            discoveredPeripherals.clear()
            central.scanForPeripheralsWithServices(
                serviceUUIDs = serviceCbuuids,
                options = mapOf<Any?, Any?>(CBCentralManagerScanOptionAllowDuplicatesKey to true),
            )
        }
    }

    override suspend fun stopScan() {
        onBleQueue {
            scanRequested = false
            if (central.state == CBManagerStatePoweredOn) {
                central.stopScan()
            }
        }
    }

    override suspend fun connect(address: String, autoConnect: Boolean): ConnectStatus {
        if (!hasConnectPermission()) return ConnectStatus.Denied
        val state = awaitSettledState()
        if (state == CBManagerStateUnauthorized) return ConnectStatus.Denied
        if (state != CBManagerStatePoweredOn) return ConnectStatus.Off

        val normalized = address.uppercase()
        val deferred = CompletableDeferred<ConnectStatus>()
        // Written and read only on [bleQueue]; queue order runs the cleanup below after the start block.
        var attempt: Long? = null
        var up = false
        try {
            val pending = onBleQueue {
                // A failed or abandoned bring-up leaves its link up; drop it rather than reuse it.
                shutdownOnQueue(emitDown = false)
                attempt = attempts.begin()
                startAttemptOnQueue(address, normalized, deferred)?.let { it to closing[normalized] }
            }
            if (pending != null) {
                val (target, previousClose) = pending
                if (previousClose != null &&
                    withTimeoutOrNull(TERMINAL_CALLBACK_MS) { previousClose.await() } == null
                ) {
                    diag.log("ios connect: cancelled link sent no terminal callback id=$normalized")
                }
                onBleQueue {
                    if (!attempts.owns(attempt)) {
                        deferred.complete(ConnectStatus.Down(0))
                        return@onBleQueue
                    }
                    closing.remove(normalized)
                    connectionGeneration++
                    activePeripheral = target
                    target.delegate = peripheralDelegate
                    connectWaiter = deferred
                    // CoreBluetooth keeps connectPeripheral pending indefinitely, including while suspended
                    // under the bluetooth-central background mode.
                    central.connectPeripheral(target, options = null)
                }
            }
            val result = if (autoConnect) {
                deferred.await()
            } else {
                withTimeoutOrNull(DIRECT_CONNECT_MS) { deferred.await() } ?: ConnectStatus.Down(8)
            }
            up = result == ConnectStatus.Up
            return result
        } finally {
            if (!up || !coroutineContext.isActive) {
                dispatch_async(bleQueue) { abandonAttemptOnQueue(attempt) }
            }
        }
    }

    /**
     * Adopts a restored link, or returns the peripheral [connect] must request once any earlier
     * connection to it has reported its terminal callback. Null means [deferred] is already settled
     * or waits on a restored in-flight request.
     */
    private fun startAttemptOnQueue(
        address: String,
        normalized: String,
        deferred: CompletableDeferred<ConnectStatus>,
    ): CBPeripheral? {
        val restored = restoredPeripherals.remove(normalized)
        val target = restored ?: resolvePeripheralOnQueue(address, normalized)
        if (target == null) {
            diag.log("ios connect could not resolve peripheral id=$normalized")
            deferred.complete(ConnectStatus.Down(0))
            return null
        }
        if (restored != null && target.state == CBPeripheralStateConnected) {
            connectionGeneration++
            activePeripheral = target
            target.delegate = peripheralDelegate
            wasUp = true
            refreshMaxWriteLengthsOnQueue(target)
            deferred.complete(ConnectStatus.Up)
            return null
        }
        if (restored != null && target.state == CBPeripheralStateConnecting) {
            connectionGeneration++
            activePeripheral = target
            target.delegate = peripheralDelegate
            connectWaiter = deferred
            return null
        }
        return target
    }

    override suspend fun disconnect() {
        onBleQueue { shutdownOnQueue(emitDown = true) }
    }

    // CoreBluetooth negotiates ATT MTU automatically during link setup; refresh the observed limits.
    override suspend fun requestMtu(mtu: Int) {
        onBleQueue {
            activePeripheral?.let(::refreshMaxWriteLengthsOnQueue)
        }
    }

    override suspend fun discover(): Boolean {
        val servicesError = suspendCancellableCoroutine<NSError?> { cont ->
            dispatch_async(bleQueue) {
                val p = activePeripheral
                if (p == null || p.state != CBPeripheralStateConnected) {
                    cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                    return@dispatch_async
                }
                val attempt = attempts.current
                pendingServices = cont
                cont.invokeOnCancellation {
                    dispatch_async(bleQueue) {
                        if (pendingServices === cont) pendingServices = null
                        abandonAttemptOnQueue(attempt)
                    }
                }
                p.discoverServices(serviceCbuuids)
            }
        }
        if (servicesError != null) return false

        val matched = CompletableDeferred<Pair<CBService, StrapGeneration>?>()
        onBleQueue {
            val p = activePeripheral
            val services = p?.services?.filterIsInstance<CBService>().orEmpty()
            val found = services.firstNotNullOfOrNull { service ->
                service.UUID.toGeneration()?.let { gen -> service to gen }
            }
            if (found != null) {
                strapGeneration = found.second
                characteristics.clear()
                refreshMaxWriteLengthsOnQueue(p!!)
            }
            matched.complete(found)
        }
        val (service, generation) = matched.await() ?: return false
        val profile = StrapUuids.gatt(generation)
        val requiredChars = listOf(profile.commandTo, profile.commandFrom, profile.events, profile.data)
        val charCbuuids = requiredChars.map { it.toCbuuid() }

        val charsError = suspendCancellableCoroutine<NSError?> { cont ->
            dispatch_async(bleQueue) {
                val p = activePeripheral
                if (p == null || p.state != CBPeripheralStateConnected) {
                    cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                    return@dispatch_async
                }
                val attempt = attempts.current
                pendingCharacteristics = cont
                cont.invokeOnCancellation {
                    dispatch_async(bleQueue) {
                        if (pendingCharacteristics === cont) pendingCharacteristics = null
                        abandonAttemptOnQueue(attempt)
                    }
                }
                p.discoverCharacteristics(charCbuuids, forService = service)
            }
        }
        if (charsError != null) return false

        val verified = CompletableDeferred<Boolean>()
        onBleQueue {
            val discovered = service.characteristics
                ?.filterIsInstance<CBCharacteristic>()
                .orEmpty()
            discovered.forEach { characteristics[it.UUID.UUIDString.uppercase()] = it }
            val allPresent = requiredChars.all { characteristics.containsKey(it.toString().uppercase()) }
            verified.complete(allPresent)
        }
        return verified.await()
    }

    override suspend fun subscribe(role: NotifyRole) {
        val targetUuid = uuidFor(role).toString().uppercase()
        val error = suspendCancellableCoroutine<NSError?> { cont ->
            dispatch_async(bleQueue) {
                val p = activePeripheral
                val char = characteristics[targetUuid]
                if (p == null || p.state != CBPeripheralStateConnected) {
                    cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                    return@dispatch_async
                }
                if (char == null) {
                    cont.resumeWith(Result.failure(IllegalStateException("missing ${role.name}")))
                    return@dispatch_async
                }
                val attempt = attempts.current
                pendingNotifyCharUuid = targetUuid
                pendingNotify = cont
                cont.invokeOnCancellation {
                    dispatch_async(bleQueue) {
                        if (pendingNotify === cont) {
                            pendingNotify = null
                            pendingNotifyCharUuid = null
                        }
                        abandonAttemptOnQueue(attempt)
                    }
                }
                p.setNotifyValue(true, forCharacteristic = char)
            }
        }
        if (error != null) error("subscribe ${role.name}: ${error.localizedDescription}")
    }

    override suspend fun write(frame: ByteArray) {
        val targetUuid = StrapUuids.gatt(strapGeneration).commandTo.toString().uppercase()
        val maxLen = maxWriteLength(withResponse = true)
        var offset = 0
        while (offset < frame.size || (offset == 0 && frame.isEmpty())) {
            val end = (offset + maxLen).coerceAtMost(frame.size)
            val chunk = if (offset == 0 && end == frame.size) frame else frame.copyOfRange(offset, end)
            val error = writeChunkWithResponse(targetUuid, chunk)
            if (error != null) error("write failed: ${error.localizedDescription}")
            if (frame.isEmpty()) break
            offset = end
        }
    }

    override suspend fun writeWithoutResponse(frame: ByteArray) {
        val targetUuid = StrapUuids.gatt(strapGeneration).commandTo.toString().uppercase()
        val maxLen = maxWriteLength(withResponse = false)
        var offset = 0
        while (offset < frame.size || (offset == 0 && frame.isEmpty())) {
            val end = (offset + maxLen).coerceAtMost(frame.size)
            val chunk = if (offset == 0 && end == frame.size) frame else frame.copyOfRange(offset, end)
            writeChunkWithoutResponse(targetUuid, chunk)
            if (frame.isEmpty()) break
            offset = end
        }
    }

    override fun maxWriteLength(withResponse: Boolean): Int =
        if (withResponse) maxWriteWithResponse else maxWriteWithoutResponse

    // CoreBluetooth has no explicit bonding call: iOS prompts and establishes encryption
    // automatically when the WHOOP strap requires an authenticated/encrypted GATT operation.
    override fun bonded(address: String): Boolean = true

    override fun reconcileRestored(pairedAddress: String?) {
        dispatch_async(bleQueue) {
            this.pairedAddress = pairedAddress
            pairingKnown = true
            reconcileRestoredOnQueue()
        }
    }

    override suspend fun bond(address: String): BondStatus = BondStatus.BONDED

    private suspend fun writeChunkWithResponse(targetUuid: String, chunk: ByteArray): NSError? =
        suspendCancellableCoroutine { cont ->
            dispatch_async(bleQueue) {
                val p = activePeripheral
                val char = characteristics[targetUuid]
                if (p == null || p.state != CBPeripheralStateConnected) {
                    cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                    return@dispatch_async
                }
                if (char == null) {
                    cont.resumeWith(Result.failure(IllegalStateException("missing command characteristic")))
                    return@dispatch_async
                }
                val attempt = attempts.current
                pendingWriteCharUuid = targetUuid
                pendingWrite = cont
                cont.invokeOnCancellation {
                    dispatch_async(bleQueue) {
                        if (pendingWrite === cont) {
                            pendingWrite = null
                            pendingWriteCharUuid = null
                        }
                        // A timed-out write can still complete later; drop the link instead of reusing it.
                        if (attempts.owns(attempt)) shutdownOnQueue(emitDown = true)
                    }
                }
                p.writeValue(
                    data = chunk.toNSData(),
                    forCharacteristic = char,
                    type = CBCharacteristicWriteWithResponse,
                )
            }
        }

    private suspend fun writeChunkWithoutResponse(targetUuid: String, chunk: ByteArray) {
        while (true) {
            val ready = suspendCancellableCoroutine<Boolean> { cont ->
                dispatch_async(bleQueue) {
                    val p = activePeripheral
                    val char = characteristics[targetUuid]
                    if (p == null || p.state != CBPeripheralStateConnected) {
                        cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                        return@dispatch_async
                    }
                    if (char == null) {
                        cont.resumeWith(Result.failure(IllegalStateException("missing command characteristic")))
                        return@dispatch_async
                    }
                    if (p.canSendWriteWithoutResponse) {
                        p.writeValue(
                            data = chunk.toNSData(),
                            forCharacteristic = char,
                            type = CBCharacteristicWriteWithoutResponse,
                        )
                        cont.resumeWith(Result.success(true))
                    } else {
                        cont.resumeWith(Result.success(false))
                    }
                }
            }
            if (ready) return
            awaitReadyToSendWriteWithoutResponse()
        }
    }

    private suspend fun awaitReadyToSendWriteWithoutResponse() {
        suspendCancellableCoroutine<Unit> { cont ->
            dispatch_async(bleQueue) {
                val p = activePeripheral
                if (p == null || p.state != CBPeripheralStateConnected) {
                    cont.resumeWith(Result.failure(IllegalStateException("Bluetooth disconnected")))
                    return@dispatch_async
                }
                if (p.canSendWriteWithoutResponse) {
                    cont.resumeWith(Result.success(Unit))
                    return@dispatch_async
                }
                pendingWriteReady = cont
                cont.invokeOnCancellation {
                    dispatch_async(bleQueue) {
                        if (pendingWriteReady === cont) pendingWriteReady = null
                    }
                }
            }
        }
    }

    private suspend fun awaitSettledState(): CBManagerState {
        val current = centralState
        if (current != CBManagerStateUnknown && current != CBManagerStateResetting) return current
        val waiter = CompletableDeferred<CBManagerState>()
        onBleQueue {
            val now = central.state
            centralState = now
            if (now != CBManagerStateUnknown && now != CBManagerStateResetting) {
                waiter.complete(now)
            } else {
                stateSettledWaiter = waiter
            }
        }
        return withTimeoutOrNull(STATE_SETTLE_MS) { waiter.await() } ?: centralState
    }

    private fun resolvePeripheralOnQueue(rawAddress: String, normalized: String): CBPeripheral? {
        discoveredPeripherals[normalized]?.let { return it }
        val nsUuid = try {
            NSUUID(uUIDString = rawAddress)
        } catch (_: Throwable) {
            null
        }
        if (nsUuid != null) {
            val retrieved = central.retrievePeripheralsWithIdentifiers(listOf(nsUuid))
                .filterIsInstance<CBPeripheral>()
                .firstOrNull()
            if (retrieved != null) {
                discoveredPeripherals[normalized] = retrieved
                return retrieved
            }
        }
        val connected = central.retrieveConnectedPeripheralsWithServices(serviceCbuuids)
            .filterIsInstance<CBPeripheral>()
            .firstOrNull { it.identifier.UUIDString.equals(rawAddress, ignoreCase = true) }
        if (connected != null) {
            discoveredPeripherals[normalized] = connected
        }
        return connected
    }

    private fun refreshMaxWriteLengthsOnQueue(peripheral: CBPeripheral) {
        maxWriteWithResponse = peripheral
            .maximumWriteValueLengthForType(CBCharacteristicWriteWithResponse)
            .toInt()
            .coerceAtLeast(DEFAULT_MAX_WRITE_LENGTH)
        maxWriteWithoutResponse = peripheral
            .maximumWriteValueLengthForType(CBCharacteristicWriteWithoutResponse)
            .toInt()
            .coerceAtLeast(DEFAULT_MAX_WRITE_LENGTH)
    }

    private fun finishConnectOnQueue(status: ConnectStatus) {
        val waiter = connectWaiter
        connectWaiter = null
        if (waiter != null && !waiter.isCompleted) waiter.complete(status)
    }

    private fun failPendingOperationsOnQueue(reason: String) {
        val failure = Result.failure<NSError?>(IllegalStateException(reason))
        pendingServices?.let {
            pendingServices = null
            if (it.isActive) it.resumeWith(failure)
        }
        pendingCharacteristics?.let {
            pendingCharacteristics = null
            if (it.isActive) it.resumeWith(failure)
        }
        pendingNotify?.let {
            pendingNotify = null
            pendingNotifyCharUuid = null
            if (it.isActive) it.resumeWith(failure)
        }
        pendingWrite?.let {
            pendingWrite = null
            pendingWriteCharUuid = null
            if (it.isActive) it.resumeWith(failure)
        }
        pendingWriteReady?.let {
            pendingWriteReady = null
            if (it.isActive) it.resumeWith(Result.failure(IllegalStateException(reason)))
        }
    }

    private fun shutdownOnQueue(emitDown: Boolean) {
        failPendingOperationsOnQueue("Bluetooth disconnected")
        val up = wasUp
        wasUp = false
        maxWriteWithResponse = DEFAULT_MAX_WRITE_LENGTH
        maxWriteWithoutResponse = DEFAULT_MAX_WRITE_LENGTH
        characteristics.clear()
        finishConnectOnQueue(ConnectStatus.Down(0))
        attempts.end()
        val current = activePeripheral
        activePeripheral = null
        if (current != null) cancelConnectionOnQueue(current)
        if (emitDown && up) connectionEvents.tryEmit(ConnectionEvent.Down(0))
    }

    /** A cancelled connect, or a bring-up operation that may still complete later, drops its link. */
    private fun abandonAttemptOnQueue(attempt: Long?) {
        if (attempts.owns(attempt)) shutdownOnQueue(emitDown = false)
    }

    private fun cancelConnectionOnQueue(peripheral: CBPeripheral) {
        peripheral.delegate = null
        if (central.state != CBManagerStatePoweredOn) return
        val key = peripheral.identifier.UUIDString.uppercase()
        if (peripheral.state != CBPeripheralStateDisconnected && key !in closing) {
            closing[key] = CompletableDeferred()
        }
        central.cancelPeripheralConnection(peripheral)
    }

    /** True when [peripheral] was being cancelled; its terminal callback belongs to no attempt. */
    private fun closedOnQueue(peripheral: CBPeripheral): Boolean {
        val waiter = closing.remove(peripheral.identifier.UUIDString.uppercase()) ?: return false
        waiter.complete(Unit)
        return true
    }

    private fun releaseClosingOnQueue() {
        closing.values.forEach { it.complete(Unit) }
        closing.clear()
    }

    // Below PoweredOff every CBPeripheral from this manager is invalid; connect retrieves by UUID again.
    private fun forgetPeripheralsOnQueue() {
        (restoredPeripherals.values + discoveredPeripherals.values).forEach { it.delegate = null }
        restoredPeripherals.clear()
        discoveredPeripherals.clear()
        restoredScan = false
    }

    private fun reconcileRestoredOnQueue() {
        if (!pairingKnown || central.state != CBManagerStatePoweredOn) return
        val cleanup = restoredCleanup(restoredPeripherals.keys, restoredScan, pairedAddress, scanRequested)
        for (key in cleanup.cancel) {
            val peripheral = restoredPeripherals.remove(key) ?: continue
            diag.log("ios cancelling restored link to unpaired id=$key")
            cancelConnectionOnQueue(peripheral)
        }
        if (cleanup.stopScan) central.stopScan()
        restoredScan = false
    }

    private fun uuidFor(role: NotifyRole): Uuid {
        val profile = StrapUuids.gatt(strapGeneration)
        return when (role) {
            NotifyRole.COMMANDS -> profile.commandFrom
            NotifyRole.EVENTS -> profile.events
            NotifyRole.DATA -> profile.data
        }
    }

    private fun roleOf(cbuuid: CBUUID): NotifyRole? {
        val profile = StrapUuids.gatt(strapGeneration)
        return when (cbuuid.UUIDString.uppercase()) {
            profile.commandFrom.toString().uppercase() -> NotifyRole.COMMANDS
            profile.events.toString().uppercase() -> NotifyRole.EVENTS
            profile.data.toString().uppercase() -> NotifyRole.DATA
            else -> null
        }
    }

    private fun CBUUID.toGeneration(): StrapGeneration? {
        val parsed = try {
            Uuid.parse(UUIDString)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return StrapUuids.generation(parsed)
    }

    private fun Uuid.toCbuuid(): CBUUID = CBUUID.UUIDWithString(toString())

    private suspend fun <T> onBleQueue(block: () -> T): T {
        val done = CompletableDeferred<T>()
        dispatch_async(bleQueue) {
            try {
                done.complete(block())
            } catch (failed: Throwable) {
                done.completeExceptionally(failed)
            }
        }
        return done.await()
    }

    private inner class CentralDelegate : NSObject(), CBCentralManagerDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            val state = central.state
            centralState = state
            if (state != CBManagerStateUnknown && state != CBManagerStateResetting) {
                stateSettledWaiter?.let {
                    stateSettledWaiter = null
                    if (!it.isCompleted) it.complete(state)
                }
            }
            val nowOn = state == CBManagerStatePoweredOn
            if (nowOn) {
                reconcileRestoredOnQueue()
                if (lastReportedPoweredOn != true) {
                    lastReportedPoweredOn = true
                    connectionEvents.tryEmit(ConnectionEvent.AdapterOn)
                }
            } else {
                shutdownOnQueue(emitDown = false)
                // No terminal callback follows once the radio is down.
                releaseClosingOnQueue()
                if (state != CBManagerStatePoweredOff) forgetPeripheralsOnQueue()
                if (lastReportedPoweredOn != false) {
                    lastReportedPoweredOn = false
                    connectionEvents.tryEmit(ConnectionEvent.AdapterOff)
                }
            }
        }

        override fun centralManager(central: CBCentralManager, willRestoreState: Map<Any?, *>) {
            val peripherals = (willRestoreState[CBCentralManagerRestoredStatePeripheralsKey] as? List<*>)
                ?.filterIsInstance<CBPeripheral>()
                .orEmpty()
            restoredScan = willRestoreState[CBCentralManagerRestoredStateScanServicesKey] != null
            for (p in peripherals) {
                val key = p.identifier.UUIDString.uppercase()
                restoredPeripherals[key] = p
                p.delegate = peripheralDelegate
                if (p.state == CBPeripheralStateConnected) {
                    refreshMaxWriteLengthsOnQueue(p)
                }
            }
            diag.log("ios central restored peripherals=${peripherals.size} scan=$restoredScan")
        }

        override fun centralManager(
            central: CBCentralManager,
            didDiscoverPeripheral: CBPeripheral,
            advertisementData: Map<Any?, *>,
            RSSI: NSNumber,
        ) {
            val address = didDiscoverPeripheral.identifier.UUIDString
            discoveredPeripherals[address.uppercase()] = didDiscoverPeripheral
            val advertised = (advertisementData[CBAdvertisementDataLocalNameKey] as? String)
                ?.takeIf { it.isNotBlank() }
                ?: didDiscoverPeripheral.name?.takeIf { it.isNotBlank() }
                ?: "WHOOP"
            val generation = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? List<*>)
                ?.filterIsInstance<CBUUID>()
                ?.firstNotNullOfOrNull { it.toGeneration() }
            hits.tryEmit(FoundStrap(address, advertised, RSSI.intValue, generation))
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            if (didConnectPeripheral !== activePeripheral) return
            didConnectPeripheral.delegate = peripheralDelegate
            wasUp = true
            refreshMaxWriteLengthsOnQueue(didConnectPeripheral)
            finishConnectOnQueue(ConnectStatus.Up)
        }

        @ObjCSignatureOverride
        override fun centralManager(
            central: CBCentralManager,
            didFailToConnectPeripheral: CBPeripheral,
            error: NSError?,
        ) {
            if (closedOnQueue(didFailToConnectPeripheral)) return
            if (didFailToConnectPeripheral !== activePeripheral) return
            activePeripheral = null
            wasUp = false
            finishConnectOnQueue(ConnectStatus.Down(error?.code?.toInt() ?: -1))
        }

        @ObjCSignatureOverride
        override fun centralManager(
            central: CBCentralManager,
            didDisconnectPeripheral: CBPeripheral,
            error: NSError?,
        ) {
            val key = didDisconnectPeripheral.identifier.UUIDString.uppercase()
            restoredPeripherals.remove(key)
            if (closedOnQueue(didDisconnectPeripheral)) return
            if (didDisconnectPeripheral !== activePeripheral) return
            val code = error?.code?.toInt() ?: 0
            failPendingOperationsOnQueue("Bluetooth disconnected ($code)")
            characteristics.clear()
            maxWriteWithResponse = DEFAULT_MAX_WRITE_LENGTH
            maxWriteWithoutResponse = DEFAULT_MAX_WRITE_LENGTH
            activePeripheral = null
            val waiting = connectWaiter
            if (waiting != null && !waiting.isCompleted) {
                finishConnectOnQueue(ConnectStatus.Down(code))
            }
            if (wasUp) {
                wasUp = false
                connectionEvents.tryEmit(ConnectionEvent.Down(code))
            }
        }
    }

    private inner class PeripheralDelegate : NSObject(), CBPeripheralDelegateProtocol {
        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            if (peripheral !== activePeripheral) return
            val cont = pendingServices ?: return
            pendingServices = null
            if (cont.isActive) cont.resumeWith(Result.success(didDiscoverServices))
        }

        override fun peripheral(
            peripheral: CBPeripheral,
            didDiscoverCharacteristicsForService: CBService,
            error: NSError?,
        ) {
            if (peripheral !== activePeripheral) return
            val cont = pendingCharacteristics ?: return
            pendingCharacteristics = null
            if (cont.isActive) cont.resumeWith(Result.success(error))
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didUpdateNotificationStateForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            if (peripheral !== activePeripheral) return
            val expected = pendingNotifyCharUuid ?: return
            if (!didUpdateNotificationStateForCharacteristic.UUID.UUIDString.equals(expected, ignoreCase = true)) {
                return
            }
            val cont = pendingNotify ?: return
            pendingNotify = null
            pendingNotifyCharUuid = null
            if (!cont.isActive) return
            if (error == null && !didUpdateNotificationStateForCharacteristic.isNotifying) {
                cont.resumeWith(Result.failure(IllegalStateException("Notifications did not enable for $expected")))
            } else {
                cont.resumeWith(Result.success(error))
            }
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didWriteValueForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            if (peripheral !== activePeripheral) return
            val expected = pendingWriteCharUuid ?: return
            if (!didWriteValueForCharacteristic.UUID.UUIDString.equals(expected, ignoreCase = true)) {
                return
            }
            val cont = pendingWrite ?: return
            pendingWrite = null
            pendingWriteCharUuid = null
            if (cont.isActive) cont.resumeWith(Result.success(error))
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didUpdateValueForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            if (peripheral !== activePeripheral || error != null) return
            val data = didUpdateValueForCharacteristic.value ?: return
            val role = roleOf(didUpdateValueForCharacteristic.UUID) ?: return
            notices.trySend(GattNotice(role, data.toByteArray(), connectionGeneration))
        }

        override fun peripheralIsReadyToSendWriteWithoutResponse(peripheral: CBPeripheral) {
            if (peripheral !== activePeripheral) return
            val cont = pendingWriteReady ?: return
            pendingWriteReady = null
            if (cont.isActive) cont.resumeWith(Result.success(Unit))
        }
    }

    internal companion object {
        const val DEFAULT_RESTORE_IDENTIFIER = "app.circlet.strap.central"
        private const val DIRECT_CONNECT_MS = 20_000L
        private const val STATE_SETTLE_MS = 2_000L
        private const val TERMINAL_CALLBACK_MS = 5_000L
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), size.toULong())
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val count = length.toInt()
    if (count == 0) return ByteArray(0)
    val src = bytes ?: return ByteArray(0)
    val out = ByteArray(count)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, count.toULong())
    }
    return out
}
