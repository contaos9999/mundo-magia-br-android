package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.ProfileRules

/** Name, hand and house, one question at a time. [original] null means a new wizard. */
@Composable
internal fun ProfileEditor(
    original: ProfileRow?, enabled: Boolean, onHouse: (String) -> Unit, onCancel: (() -> Unit)?,
    onSave: (nickname: String, left: Boolean, house: String) -> Unit,
) {
    val id = original?.id ?: "new"
    var step by rememberSaveable(id) { mutableIntStateOf(0) }
    var nickname by rememberSaveable(id) { mutableStateOf(original?.nickname.orEmpty()) }
    var left by rememberSaveable(id) { mutableStateOf(original?.handedness == "LEFT") }
    var house by rememberSaveable(id) { mutableStateOf(original?.house.orEmpty()) }
    val name = ProfileRules.normalizeNickname(nickname)
    MMBRSectionCard(if (original == null) "Novo perfil" else "Mudar meu perfil") {
        MagicProgressTrack("Passo ${step + 1} de 3", step + 1, 3)
        when (step) {
            0 -> {
                MagicGuidance("Como você quer se chamar?")
                OutlinedTextField(nickname, { nickname = it.take(30) }, Modifier.fillMaxWidth(), enabled, label = { Text("Apelido do perfil") }, singleLine = true)
            }
            1 -> {
                MagicGuidance("Com qual mão você segura a varinha?")
                PictureGrid(listOf(false, true)) { side ->
                    PictureCard(if (side) "Canhoto" else "Destro", { left = side }, enabled, highlighted = left == side, chosen = left == side,
                        note = if (side) "Mão esquerda" else "Mão direita") { WandHandPicture(side, Modifier.fillMaxWidth().height(110.dp)) }
                }
            }
            else -> {
                fun choose(chosen: String) { if (house != chosen && validProfileHouse(chosen)) { house = chosen; onHouse(chosen) } }
                var ceremony by rememberSaveable(id) { mutableStateOf(false) }
                MagicGuidance("O cálice pode mostrar a sua casa. Ou escolha você mesmo.")
                Button({ ceremony = true }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Ir à cerimônia da casa") }
                ProfileHousePicker(house, enabled, ::choose)
                if (ceremony) HouseCeremonyDialog(::choose) { ceremony = false }
            }
        }
        val ready = when (step) { 0 -> name != null; 1 -> true; else -> name != null && house.isNotEmpty() && validProfileHouse(house) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) OutlinedButton({ step-- }, Modifier.weight(1f).heightIn(min = 48.dp), enabled) { Text("Voltar um passo") }
            Button({ if (step < 2) step++ else name?.let { onSave(it, left, house) } }, Modifier.weight(1f).heightIn(min = 48.dp), enabled && ready) {
                Text(if (step < 2) "Continuar" else if (original == null) "Criar perfil" else "Salvar perfil")
            }
        }
        if (onCancel != null) TextButton(onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled) { Text("Deixar como está") }
    }
}

/** Who plays today: each wizard with the crest of the house. */
@Composable
internal fun ProfileGallery(profiles: List<ProfileRow>, activeId: String?, enabled: Boolean, onSelect: (ProfileRow) -> Unit) {
    if (profiles.isEmpty()) return
    AccessibleSectionTitle("Quem vai brincar?")
    PictureGrid(profiles) { p ->
        val chosen = p.id == activeId
        PictureCard(if (chosen) "Ativo: " + p.nickname else "Selecionar " + p.nickname, { onSelect(p) }, enabled, highlighted = chosen) {
            ProfileCrest(p.house, Modifier.fillMaxWidth().height(84.dp))
        }
    }
}
