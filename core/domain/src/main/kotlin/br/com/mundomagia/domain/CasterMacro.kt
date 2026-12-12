package br.com.mundomagia.domain

sealed interface CasterMacroCommand {
    data class Led(val group: Int, val red: Int, val green: Int, val blue: Int, val fadeMs: Int) : CasterMacroCommand
    data class Wait(val durationMs: Int) : CasterMacroCommand
    data object Clear : CasterMacroCommand
    data class Vibrate(val durationMs: Int) : CasterMacroCommand
}

/** Bounded candidate frames. A transport must validate its firmware before queuing multiple frames. */
object CasterMacro {
    fun sequence(
        commands: List<CasterMacroCommand>,
        attPayload: Int,
        verifiedContinuation: Boolean = false,
    ): CasterMacroSequence? {
        val packets = frames(commands, attPayload)
        return if (packets.size == 1 || verifiedContinuation) CasterMacroSequence(packets) else null
    }

    fun frames(commands: List<CasterMacroCommand>, attPayload: Int): List<ByteArray> {
        require(commands.size in 1..16 && attPayload in CasterAtt.DEFAULT_PAYLOAD..CasterProtocol.MAX_ATTRIBUTE_BYTES)
        var totalMs = 0
        val frames = mutableListOf<ByteArray>()
        var frame = arrayListOf<Byte>(0x68)
        for (command in commands) {
            val (bytes, duration) = encode(command)
            totalMs += duration
            require(totalMs <= 2500)
            if (frame.size + bytes.size > attPayload) {
                frames.add(frame.toByteArray())
                frame = arrayListOf(0x68)
            }
            frame.addAll(bytes.toList())
        }
        frames.add(frame.toByteArray())
        return frames
    }

    private fun encode(command: CasterMacroCommand): Pair<ByteArray, Int> = when (command) {
        is CasterMacroCommand.Led -> {
            require(command.group in 0..3 && command.fadeMs in 0..1000)
            require(listOf(command.red, command.green, command.blue).all { it in 0..64 })
            byteArrayOf(0x22, command.group.toByte(), command.red.toByte(), command.green.toByte(),
                command.blue.toByte(), command.fadeMs.toByte(), (command.fadeMs shr 8).toByte()) to command.fadeMs
        }
        is CasterMacroCommand.Wait -> duration(0x10, command.durationMs)
        CasterMacroCommand.Clear -> byteArrayOf(0x20) to 0
        is CasterMacroCommand.Vibrate -> {
            require(command.durationMs <= 800)
            duration(0x50, command.durationMs)
        }
    }

    private fun duration(opcode: Byte, durationMs: Int): Pair<ByteArray, Int> {
        require(durationMs in 1..1000)
        return byteArrayOf(opcode, durationMs.toByte(), (durationMs shr 8).toByte()) to durationMs
    }
}

/** A connection owner sends one packet at a time and discards this sequence when its grant ends. */
class CasterMacroSequence internal constructor(private val frames: List<ByteArray>) {
    private var cursor = 0
    private var waiting = false
    private var cancelled = false

    fun next(): ByteArray? {
        if (cancelled || waiting || cursor >= frames.size) return null
        waiting = true
        return frames[cursor++].copyOf()
    }

    fun acknowledge(success: Boolean): Boolean {
        if (!waiting || cancelled) return false
        waiting = false
        if (!success) cancel()
        return success && cursor < frames.size
    }

    fun cancel() {
        cancelled = true
        waiting = false
    }
}
