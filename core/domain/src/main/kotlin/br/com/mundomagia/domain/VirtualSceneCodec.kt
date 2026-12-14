package br.com.mundomagia.domain

import java.util.Base64

/** Persistence format for simulations only. Loading never opens a session or sends a command. */
object VirtualSceneCodec {
    private fun enc(s: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun dec(s: String): String {
        val value = String(Base64.getUrlDecoder().decode(s), Charsets.UTF_8)
        require(enc(value) == s)
        return value
    }
    fun encode(scene: VirtualScene): String {
        require(scene.valid())
        val window = scene.window?.let { "${it.startMinute},${it.endMinute},${enc(it.zone)}" } ?: "-"
        val actions = scene.actions.joinToString(",") { "${it.operation.name}:${it.value}" }
        return "1|${enc(scene.name)}|$window|$actions"
    }
    fun decode(raw: String): VirtualScene {
        require(raw.length in 1..4096)
        val parts = raw.split('|')
        require(parts.size == 4 && parts[0] == "1")
        val window = if (parts[2] == "-") null else {
            val w = parts[2].split(',')
            require(w.size == 3)
            SceneWindow(w[0].toInt(), w[1].toInt(), dec(w[2]))
        }
        val actions = parts[3].split(',').map {
            val a = it.split(':')
            require(a.size == 2)
            VirtualAction(VirtualOperation.valueOf(a[0]), a[1].toInt())
        }
        val scene = VirtualScene(dec(parts[1]), actions, window)
        require(scene.valid() && encode(scene) == raw)
        return scene
    }
}
