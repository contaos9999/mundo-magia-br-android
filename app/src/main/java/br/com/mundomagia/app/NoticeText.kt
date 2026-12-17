package br.com.mundomagia.app

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.delay
import kotlin.reflect.KProperty

internal const val NOTICE_DURATION_MS=5000L

/** A repeated identical message is a new event, not a stale confirmation. */
internal class NoticeState<T>(initial:T) {
    private var value by mutableStateOf(initial)
    var revision by mutableLongStateOf(0L)
        private set
    operator fun getValue(thisRef:Any?,property:KProperty<*>):T=value
    operator fun setValue(thisRef:Any?,property:KProperty<*>,next:T){
        value=next
        revision++
    }
}

/** Presentation only. Expiry never grants, revokes or changes operational state. */
@Composable internal fun NoticeText(
    message:String?,
    revision:Long=0L,
    persistent:Boolean=false,
    modifier:Modifier=Modifier,
    style:TextStyle=LocalTextStyle.current
){
    var visible by remember(message,revision,persistent){mutableStateOf(!message.isNullOrBlank())}
    LaunchedEffect(message,revision,persistent){
        if(!persistent&&!message.isNullOrBlank()){
            delay(NOTICE_DURATION_MS)
            visible=false
        }
    }
    if(visible&&!message.isNullOrBlank()){
        Text(message,modifier=modifier.semantics{liveRegion=LiveRegionMode.Polite},style=style)
    }
}
