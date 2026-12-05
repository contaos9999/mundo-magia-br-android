package br.com.mundomagia.domain

/** Strict preflight for the supported BLE provisioning subset. Never stores or logs credentials. */
object MatterProvisioningInput {
    fun wifi(ssid: String, password: CharArray): Boolean {
        // The pinned JNI uses modified UTF-8. Restrict this path to printable ASCII
        // until a byte-preserving native interface has been validated.
        return ssid.length in 1..32 && ssid.all { it in ' '..'~' } &&
            (password.isEmpty() || (password.size in 8..63 && password.all { it in ' '..'~' }))
    }

    /** Validate a complete Thread Active Operational Dataset, not a pending dataset. */
    fun thread(dataset: ByteArray): Boolean {
        if (dataset.size !in 1..254) return false
        var pos = 0
        val fields = mutableMapOf<Int, IntRange>()
        val sizes = mapOf(0 to 3, 1 to 2, 2 to 8, 4 to 16, 5 to 16, 7 to 8, 14 to 8)
        while (pos < dataset.size) {
            if (dataset.size - pos < 2) return false
            val type = dataset[pos++].toInt() and 255
            val size = dataset[pos++].toInt() and 255
            if (size == 0 || size > dataset.size - pos || type in fields) return false
            if (type !in sizes && type !in setOf(3, 12, 53)) return false
            if (sizes[type]?.let { it != size } == true) return false
            if (type == 3 && (size !in 1..16 || (pos until pos + size).any { dataset[it].toInt() !in 32..126 })) return false
            if (type == 12 && size !in 3..4) return false
            fields[type] = pos until pos + size
            pos += size
        }
        if (fields.keys != sizes.keys + setOf(3, 12, 53)) return false
        fun byte(i: Int) = dataset[i].toInt() and 255
        fun index(type: Int) = fields.getValue(type).first
        val ch = index(0)
        val channel = byte(ch + 1) * 256 + byte(ch + 2)
        if (byte(ch) != 0 || channel !in 11..26) return false
        val pan = index(1)
        if (byte(pan) == 255 && byte(pan + 1) == 255) return false
        if (byte(index(7)) != 0xfd || fields.getValue(2).all { byte(it) == 255 }) return false
        // Reject absent/all-zero master key, PSKc, extended PAN ID, and active timestamp.
        if (listOf(2, 4, 5, 14).any { type -> fields.getValue(type).all { byte(it) == 0 } }) return false
        // Channel Mask TLV uses reversed bit numbering on the wire (OpenThread active -x).
        val mask = fields.getValue(53)
        if (mask.count() != 6 || byte(mask.first) != 0 || byte(mask.first + 1) != 4) return false
        val bits = (0..3).fold(0L) { value, i -> (value shl 8) or byte(mask.first + 2 + i).toLong() }
        return bits and (1L shl (31 - channel)) != 0L && bits and 0x001fffe0L == bits
    }

    /** Exact QR discriminator and advertised VID/PID; advertisements are not attestation. */
    fun matchingAdvertisement(raw: ByteArray, discriminator: Int, vendor: Int, product: Int): Boolean {
        if (raw.size != 8 || discriminator !in 0..4095 || vendor !in 1..0xffef || product !in 1..65535) return false
        fun b(i: Int) = raw[i].toInt() and 255
        return b(0) == 0 && b(1) + 256 * b(2) == discriminator &&
            b(3) + 256 * b(4) == vendor && b(5) + 256 * b(6) == product
    }
}
