package br.com.mundomagia.domain

/** Original, bundled effects for the six simulator gestures. No sound on rejected gestures. */
object CinematicGestureSound {
    fun asset(gesture:LabGesture):String="cinematic_sfx_v34/"+when(gesture){
        LabGesture.UP->"ascensao.ogg"
        LabGesture.DOWN->"descida.ogg"
        LabGesture.RIGHT->"projecao.ogg"
        LabGesture.LEFT->"retorno.ogg"
        LabGesture.CIRCLE->"espiral.ogg"
        LabGesture.ZIGZAG->"centelha.ogg"
    }
}
