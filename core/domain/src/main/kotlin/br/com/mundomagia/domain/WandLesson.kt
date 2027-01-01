package br.com.mundomagia.domain

/** The guided lesson: two rounds to learn and two to check, each with other movements made on purpose. */
class WandLesson(val calibration: PhysicalImuCalibration) {
    /** [label] is null for a movement that is none of the six. */
    data class Step(val label: LabGesture?, val checking: Boolean)

    private val learned = mutableListOf<PhysicalExample>()
    private val checked = mutableListOf<PhysicalExample>()
    private val queue = ArrayDeque<Step>()

    init {
        for (checking in listOf(false, true)) repeat(2) {
            LabGesture.entries.forEach { queue += Step(it, checking) }
            repeat(3) { queue += Step(null, checking) }
        }
    }

    val step: Step? get() = queue.firstOrNull()
    val done get() = learned.size + checked.size
    val total get() = done + queue.size

    /** False when the same reading came twice; the step stays. */
    fun take(feature: ImuFeature): Boolean {
        val now = step ?: return false
        if ((learned + checked).any { it.feature == feature }) return false
        (if (now.checking) checked else learned) += PhysicalExample(now.label, feature)
        queue.removeFirst()
        return true
    }

    /** The new model, or null after asking again only for what was mixed up. */
    fun finish(previous: PhysicalTemplateModel?): PhysicalTemplateModel? {
        if (step != null) return null
        PhysicalTemplateLearning.propose(previous, learned, checked, calibration)?.let { return it }
        val draft = PhysicalTemplateModel(1, PhysicalTemplateLearning.average(learned), calibration)
        val confused = checked.filter { PhysicalTemplateLearning.classify(draft, it.feature) != it.label }
        checked.removeAll(confused)
        confused.mapNotNull { it.label }.distinct().forEach { queue += Step(it, false) }
        confused.forEach { queue += Step(it.label, true) }
        return null
    }

    /** Nothing left to ask and still no model, or too many examples: only a new lesson helps. */
    val stuck get() = step == null || learned.size + queue.count { !it.checking } > 120
}

/**
 * A movement the real wand recognized, as the drawing of that movement: the games read one kind of drawing only.
 * It is play and practice; it never opens a lamp or any other device.
 */
object WandDrawing {
    fun points(path: List<Pair<Double, Double>>, heldMs: Long, now: Long): List<Point> {
        val lasted = heldMs.coerceIn(120, 900)
        return path.mapIndexed { i, (x, y) -> Point(x, y, now - lasted + lasted * i / path.lastIndex) }
    }
}

/** Answers given with the wand: each option has its own way, one movement or the movements of its spell. */
class WandAnswer(private val ways: List<List<LabGesture>>) {
    private val made = mutableListOf<LabGesture>()
    val progress get() = made.size

    /** The chosen option, or null while the way is incomplete. A movement that fits nothing starts again. */
    fun take(gesture: LabGesture): Int? {
        made += gesture
        if (ways.none { it.take(made.size) == made }) { made.clear(); return null }
        return ways.indexOf(made).takeIf { it >= 0 }?.also { made.clear() }
    }

    companion object {
        /** Left, up and right, in the order the options are read. */
        fun simple(options: Int): List<List<LabGesture>> = when (options) {
            1 -> listOf(LabGesture.UP)
            2 -> listOf(LabGesture.LEFT, LabGesture.RIGHT)
            else -> listOf(LabGesture.LEFT, LabGesture.UP, LabGesture.RIGHT, LabGesture.DOWN, LabGesture.CIRCLE, LabGesture.ZIGZAG).take(options)
        }.map(::listOf)

        /** The ways of the spells named by the options. The simple ones when an option is not a spell or is the beginning of another. */
        fun of(options: List<String>): List<List<LabGesture>> {
            val spells = options.mapNotNull { name -> SpellBook.entries.firstOrNull { it.name == name }?.let { CatalogueGuides.entries[it.id] } }
            val clear = spells.size == options.size &&
                spells.indices.none { i -> spells.indices.any { j -> i != j && spells[j].take(spells[i].size) == spells[i] } }
            return if (clear) spells else simple(options.size)
        }
    }
}
