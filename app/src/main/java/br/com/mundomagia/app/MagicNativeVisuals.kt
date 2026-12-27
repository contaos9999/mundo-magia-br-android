package br.com.mundomagia.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.TextView

internal object MagicNativeVisuals {
    private val gold=Color.rgb(226,193,127)
    private val ink=Color.rgb(9,20,38)
    fun dp(context:Context,value:Int)=(value*context.resources.displayMetrics.density+.5f).toInt()
    fun panel(context:Context)=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.rgb(36,53,79),ink)).apply{
        cornerRadius=dp(context,16).toFloat()
        setStroke(dp(context,1),gold)
    }
    fun label(view:TextView,sp:Float){
        view.textSize=sp;view.setTextColor(Color.rgb(248,241,226))
        val p=dp(view.context,12);view.setPadding(p,p,p,p)
        view.background=panel(view.context)
    }
    fun button(view:Button){
        val states=arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf())
        view.backgroundTintList=ColorStateList(states,intArrayOf(Color.rgb(75,84,101),gold))
        view.setTextColor(ColorStateList(states,intArrayOf(Color.rgb(190,190,190),ink)))
        view.minHeight=dp(view.context,48);view.isAllCaps=false
    }
    fun acknowledge(activity:Activity,title:String,message:String){
        if(activity.isFinishing||activity.isDestroyed)return
        val content=TextView(activity).apply{label(this,18f);text=message}
        val dialog=AlertDialog.Builder(activity).setTitle(title).setView(content).setCancelable(false).setPositiveButton("OK",null).create()
        dialog.show();dialog.window?.setBackgroundDrawable(panel(activity));dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.let(::button)
    }
}
