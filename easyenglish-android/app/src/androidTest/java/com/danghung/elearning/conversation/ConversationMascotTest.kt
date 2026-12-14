package com.danghung.elearning.conversation

import android.graphics.*
import android.view.ContextThemeWrapper
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConversationMascotTest {
    @Test fun renderModesAndReactionsWithTransparentEdges() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context=ContextThemeWrapper(instrumentation.targetContext,com.danghung.elearning.R.style.Theme_ELearning)
            val states=listOf("READY" to "NEUTRAL","LISTENING" to "NEUTRAL","THINKING" to "NEUTRAL","SPEAKING" to "NEUTRAL",
                "READY" to "CELEBRATE","READY" to "PLEASED","READY" to "NEUTRAL","READY" to "ENCOURAGE")
            val sheet=Bitmap.createBitmap(960,480,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(sheet);canvas.drawColor(Color.rgb(245,247,252))
            val label=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.DKGRAY;textSize=14f;textAlign=Paint.Align.CENTER }
            val hashes=mutableListOf<Int>()
            states.forEachIndexed { index,(mode,reaction) ->
                val view=ConversationAvatar(context).apply { this.mode=mode;this.reaction=reaction }
                view.measure(View.MeasureSpec.makeMeasureSpec(220,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(220,View.MeasureSpec.EXACTLY));view.layout(0,0,220,220)
                val bitmap=Bitmap.createBitmap(220,220,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))
                assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
                assertTrue(Color.alpha(bitmap.getPixel(110,120))>0)
                val pixels=IntArray(220*220);bitmap.getPixels(pixels,0,220,0,0,220,220);hashes.add(pixels.contentHashCode())
                val x=(index%4)*240f;val y=(index/4)*240f
                canvas.drawBitmap(bitmap,x+10,y, null);canvas.drawText(if(index<4)mode else reaction,x+120,y+233,label);bitmap.recycle()
            }
            assertTrue("Expressions should visibly differ",hashes.distinct().size>=6)
            val folder=File(instrumentation.targetContext.filesDir,"test-artifacts").apply{mkdirs()}
            File(folder,"conversation-mascot-states.png").outputStream().use{sheet.compress(Bitmap.CompressFormat.PNG,100,it)};sheet.recycle()
        }
    }
}
