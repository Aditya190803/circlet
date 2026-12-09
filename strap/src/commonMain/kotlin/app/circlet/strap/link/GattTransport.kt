package app.circlet.strap.link

import app.circlet.core.CoreError
import app.circlet.core.FoundStrap
import app.circlet.core.Outcome
import app.circlet.core.StrapError
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/** Which notify characteristic a chunk arrived on. Each one has its own reassembler. */
enum class NotifyRole {
    COMMANDS,
    EVENTS,
    DATA,
}

data class GattNotice(val role: NotifyRole, val bytes: ByteArray, val connectionGeneration: Long = 0)

enum class BondStatus {
    BONDED,
    FAILED,
    HELD,
}

sealed interface ConnectStatus {
    data object Up : ConnectStatus
    data object Off : ConnectStatus
    data object Denied : ConnectStatus
    data class Down(val status: Int) : ConnectStatus
}

sealed interface ConnectionEvent {
    data object AdapterOn : ConnectionEvent
    data object AdapterOff : ConnectionEvent
    data class Down(val status: Int) : ConnectionEvent
}

/**
 * Platform-neutral BLE transport. Android uses BluetoothGatt, iOS uses CoreBluetooth,
 * and tests use a fake so the session and the queue never touch platform Bluetooth stacks.
 */
interface GattTransport {
    val strapGeneration: app.circlet.core.StrapGeneration get() = app.circlet.core.StrapGeneration.GEN4
    val connectionGeneration: Long get() = 0
    val notifications: Flow<GattNotice>
    val connections: Flow<ConnectionEvent>
    val scanHits: Flow<FoundStrap>

    fun bluetoothEnabled(): Boolean

    fun hasScanPermission(): Boolean

    fun hasConnectPermission(): Boolean

    suspend fun startScan()

    suspend fun stopScan()

    suspend fun connect(address: String, autoConnect: Boolean): ConnectStatus

    suspend fun disconnect()

    suspend fun requestMtu(mtu: Int)

    /** True when a supported service and its four characteristics are present. Pins [strapGeneration]. */
    suspend fun discover(): Boolean

    suspend fun subscribe(role: NotifyRole)

    /** Write with response. Completes when the stack acknowledges the write. */
    suspend fun write(frame: ByteArray)

    /** Write without response, respecting flow control when the stack reports backpressure. */
    suspend fun writeWithoutResponse(frame: ByteArray) = write(frame)

    /** Maximum single-write payload length supported by the current link. */
    fun maxWriteLength(withResponse: Boolean = true): Int = DEFAULT_MAX_WRITE_LENGTH

    /** Asks for the fastest link the radio allows before a history drain. A radio may ignore it. */
    suspend fun boostLink() = Unit

    fun bonded(address: String): Boolean

    suspend fun bond(address: String): BondStatus

    /**
     * Names the persisted pairing ([pairedAddress] null when unpaired) so a stack that restores
     * connections across process launches can drop any it restored for a strap that is not paired.
     */
    fun reconcileRestored(pairedAddress: String?) = Unit
}

/** ATT default payload length (MTU 23 minus 3-byte ATT header). */
const val DEFAULT_MAX_WRITE_LENGTH = 20

/** 133 is the Android GATT failure WHOOP links return when another app already holds the strap. */
const val GATT_HELD_BY_OTHER = 133

fun connectFailure(status: ConnectStatus): Outcome<Unit>? = when (status) {
    ConnectStatus.Up -> null
    ConnectStatus.Off -> Outcome.Err(CoreError.Strap(StrapError.BluetoothOff))
    ConnectStatus.Denied -> Outcome.Err(CoreError.Strap(StrapError.PermissionMissing))
    is ConnectStatus.Down -> Outcome.Err(
        CoreError.Strap(
            if (status.status == GATT_HELD_BY_OTHER) {
                StrapError.Rejected("The strap is connected to another app")
            } else {
                StrapError.LinkLost
            },
        ),
    )
}

/** Spacing OpenStrap leaves between the session-open writes. */
val SESSION_GAP: Duration = 120.milliseconds

/** Clock instant the session writes. Tests pass the value; production passes [Instant] from the time source. */
fun epochSecond(now: Instant): Long = now.epochSeconds
