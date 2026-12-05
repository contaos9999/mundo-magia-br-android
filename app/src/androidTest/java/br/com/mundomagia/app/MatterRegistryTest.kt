package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class MatterRegistryTest{
 @Test fun registryMustProveMatterPlatform(){
    fun response(platform:String,disabled:String?=null)=JSONObject().put("id",1).put("type","result").put("success",true).put("result",JSONObject().put("entity_id","light.sala").put("platform",platform).put("device_id","device").put("disabled_by",disabled?:JSONObject.NULL))
    assertTrue(MatterRegistry.accepted(response("matter"),"light.sala"))
    assertFalse(MatterRegistry.accepted(response("hue"),"light.sala"))
    assertFalse(MatterRegistry.accepted(response("matter","user"),"light.sala"))
    assertFalse(MatterRegistry.accepted(response("matter"),"light.outro"))
    assertFalse(MatterRegistry.accepted(JSONObject(),"light.sala"))
 }
}
