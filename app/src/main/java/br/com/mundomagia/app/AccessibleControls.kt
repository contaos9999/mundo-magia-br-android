package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable fun AccessibleSectionTitle(label:String,large:Boolean=true){
    Text(label,modifier=Modifier.semantics{heading()},style=if(large)MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
}
@Composable fun AccessibleEmergencyStop(onStop:()->Unit){
    Button(onClick=onStop,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
        Text("Parar tudo, inclusive programação")
    }
}
