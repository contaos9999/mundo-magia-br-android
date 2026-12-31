package br.com.mundomagia.domain

import java.util.UUID

// Independent Kotlin implementation of wire facts observed in the MIT-licensed
// eigger/hass-magic-caster-wand, documented in docs/PROTOCOLO_F02.md.
// Compatibility with a physical device must be measured; not a certified driver.
enum class CasterKind(val suffix: String) {
    WAND("544d6163c577"), BOX("54686f72c577");
    fun uuid(id: Int): UUID {
        require(id in 1..3)
        return UUID.fromString("5742000$id-587e-48a0-974c-$suffix")
    }
}
data class ImuSample(val gx: Int, val gy: Int, val gz: Int, val ax: Int, val ay: Int, val az: Int)
sealed interface CasterReport {
    data class Touch(val mask: Int): CasterReport { val all get() = mask and 15 == 15 }
    data class NativeSpell(val label: String): CasterReport
    data class Imu(val firstIndex: Int, val samples: List<ImuSample>): CasterReport
    data class Firmware(val version: String): CasterReport
    data class BoxStatus(val lidRemoved: Boolean?, val wandPresent: Boolean?, val usbConnected: Boolean?): CasterReport
    /** Model, product or serial number, as the wand wrote it. */
    data class Product(val step: WandInfoStep, val value: String): CasterReport
    data class BoxAddress(val value: String?): CasterReport
    data object KeepaliveChallenge : CasterReport
    data object ChallengeResponse : CasterReport
    data object KeepalivePong : CasterReport
}
object CasterProtocol {
    const val MAX_ATTRIBUTE_BYTES = 512
    val batteryService: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val batteryCharacteristic: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    val cccd: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private fun Byte.u() = toInt() and 255
    private fun ByteArray.u16(i: Int) = this[i].u() or (this[i+1].u() shl 8)
    private fun ByteArray.s16(i: Int) = u16(i).toShort().toInt()
    fun battery(p: ByteArray): Int? = p.singleOrNull()?.u()?.takeIf { it <= 100 }
    fun decode(kind: CasterKind, p: ByteArray): CasterReport? {
        if (p.isEmpty() || p.size > MAX_ATTRIBUTE_BYTES) return null
        if (p[0].u() == 0) return if (p.size in 2..9)
            CasterReport.Firmware(p.drop(1).joinToString(".") { it.u().toString() }) else null
        if (kind == CasterKind.BOX) {
            if (p.size != 2) return null
            val v=p[1].u()
            return when(p[0].u()) {
                0x10 -> if(v in 0..3) CasterReport.BoxStatus(v and 1 != 0,v and 2 != 0,null) else null
                0x11 -> if(v in 0..1) CasterReport.BoxStatus(v==1,null,null) else null
                0x12 -> if(v in 0..1) CasterReport.BoxStatus(null,v==1,null) else null
                0x13 -> if(v in 0..1) CasterReport.BoxStatus(null,null,v==1) else null
                else -> null
            }
        }
        return when(p[0].u()) {
            0x01 -> when (p.size) {
                1 -> CasterReport.KeepaliveChallenge
                3 -> CasterReport.ChallengeResponse
                else -> null
            }
            0x09 -> if (p.size < 7) null else p.copyOfRange(1, 7).reversed().joinToString(":") { "%02X".format(it.u()) }
                .let { CasterReport.BoxAddress(it.takeIf { a -> a != "00:00:00:00:00:00" }) }
            0x0e -> product(p)
            0x02 -> CasterReport.KeepalivePong.takeIf { p.size == 1 }
            0x10 -> if(p.size==2) CasterReport.Touch(p[1].u() and 15) else null
            0x24 -> {
                if(p.size<5) return null
                val n=p[3].u()
                if(n !in 1..64 || p.size < 4+n) return null
                val raw=p.copyOfRange(4,4+n)
                if(raw.any { it.u() !in 32..126 && it.u()!=0 }) return null
                val label=raw.toString(Charsets.US_ASCII).replace("\u0000","").replace('_',' ').trim()
                if(label.isBlank() || label.any { !it.isLetterOrDigit() && it !in " -'" }) null else CasterReport.NativeSpell(label)
            }
            0x2c -> {
                if(p.size<4) return null
                val n=p[3].u()
                if(n==0 || p.size != 4+12*n) return null
                CasterReport.Imu(p.u16(1),(0 until n).map { j ->
                    val i=4+12*j
                    ImuSample(p.s16(i),p.s16(i+2),p.s16(i+4),p.s16(i+6),p.s16(i+8),p.s16(i+10))
                })
            }
            else -> null
        }
    }
    private fun product(p: ByteArray): CasterReport.Product? {
        if (p.size < 3) return null
        val step = when (p[1].u()) { 1 -> WandInfoStep.SERIAL; 2 -> WandInfoStep.PRODUCT; 4 -> WandInfoStep.MODEL; else -> return null }
        if (step == WandInfoStep.SERIAL) return if (p.size < 6) null else
            CasterReport.Product(step, (0..3).sumOf { p[2 + it].u().toLong() shl (8 * it) }.toString())
        val text = p.copyOfRange(2, p.size).toString(Charsets.US_ASCII).trimEnd('\u0000', ' ')
        return if (text.isEmpty() || text.length > 40 || !text.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }) null
            else CasterReport.Product(step, text)
    }
    fun firmware()=byteArrayOf(0)
    fun keepalive(kind: CasterKind): ByteArray? =
        if (kind == CasterKind.WAND) byteArrayOf(0x01) else null
    fun startImu(kind: CasterKind): ByteArray? = if(kind==CasterKind.WAND) byteArrayOf(0x30,0,0x80.toByte()) else null
    fun stopImu(kind: CasterKind): ByteArray? = if(kind==CasterKind.WAND) byteArrayOf(0x31) else null
    fun boxRequest(kind: CasterKind, opcode: Int): ByteArray? = if(kind==CasterKind.BOX && opcode in 0x10..0x13) byteArrayOf(opcode.toByte()) else null
    fun clear()=byteArrayOf(0x40)
    // One bounded on-device sequence, TIP only, conservative intensity, no loops.
    fun ledProbe() = CasterMacro.frames(listOf(
        CasterMacroCommand.Led(0, 32, 32, 32, 0),
        CasterMacroCommand.Wait(500),
        CasterMacroCommand.Clear,
    ), CasterAtt.DEFAULT_PAYLOAD).single()
    // One motor pulse; firmware may impose approximately 800 ms.
    fun vibrate(kind: CasterKind): ByteArray? = if (kind == CasterKind.WAND)
        CasterMacro.frames(listOf(CasterMacroCommand.Vibrate(800)), CasterAtt.DEFAULT_PAYLOAD).single() else null
}
