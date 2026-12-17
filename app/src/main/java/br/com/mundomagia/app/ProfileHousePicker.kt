package br.com.mundomagia.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign

private data class HouseOption(val id:String,val label:String,val crest:Int)
private val houseOptions=listOf(
    HouseOption("gryffindor","Grifinória",R.drawable.mmbr_house_gryffindor),
    HouseOption("hufflepuff","Lufa-Lufa",R.drawable.mmbr_house_hufflepuff),
    HouseOption("ravenclaw","Corvinal",R.drawable.mmbr_house_ravenclaw),
    HouseOption("slytherin","Sonserina",R.drawable.mmbr_house_slytherin),
)
internal fun validProfileHouse(id:String)=id.isEmpty()||houseOptions.any{it.id==id}

@Composable internal fun ProfileHouseIdentity(nickname:String?,house:String){
    val option=houseOptions.firstOrNull{it.id==house}
    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){
        if(option!=null) Image(painterResource(option.crest),contentDescription=option.label,modifier=Modifier.size(100.dp))
        else Text("Sua jornada começa aqui",style=MaterialTheme.typography.titleMedium)
        if(nickname!=null) Text(nickname,style=MaterialTheme.typography.headlineSmall)
        if(option!=null) Text(option.label,color=Color(0xFFFFD78A))
    }
}
@Composable internal fun ProfileHousePicker(selected:String,enabled:Boolean,onSelect:(String)->Unit){
    Text("Escolha sua casa",style=MaterialTheme.typography.titleLarge)
    Column(Modifier.fillMaxWidth().selectableGroup(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        houseOptions.chunked(2).forEach{pair->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                pair.forEach{house->
                    val checked=selected==house.id
                    Surface(modifier=Modifier.weight(1f).selectable(selected=checked,enabled=enabled,role=Role.RadioButton,onClick={onSelect(house.id)}),
                        shape=RoundedCornerShape(12.dp),color=if(checked)Color(0xFF30304A)else Color(0xFF111B30),
                        border=BorderStroke(if(checked)2.dp else 1.dp,if(checked)Color(0xFFFFD78A)else Color(0xFF675637))){
                        Column(Modifier.fillMaxWidth().padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Image(painterResource(house.crest),contentDescription=null,modifier=Modifier.size(76.dp))
                            Text(house.label,color=Color.White,textAlign=TextAlign.Center)
                            if(checked) Text("Selecionada",color=Color(0xFFFFD78A),style=MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
