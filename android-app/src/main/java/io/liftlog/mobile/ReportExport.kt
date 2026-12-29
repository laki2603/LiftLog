package io.liftlog.mobile

import android.graphics.*
import android.graphics.pdf.PdfDocument
import io.liftlog.core.WorkoutSummary
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ReportExport {
    fun pdf(text:String,out:OutputStream){
        val doc=PdfDocument()
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(28,36,29);textSize=11f;typeface=Typeface.create(Typeface.SANS_SERIF,Typeface.NORMAL)}
        val lineHeight=17f;val maxWidth=510f
        val lines=text.lines().flatMap{line->
            if(line.isEmpty())listOf("")else{
                val rows=mutableListOf<String>();var word=""
                line.split(" ").forEach{w->
                    if(paint.measureText(if(word.isBlank())w else "$word $w")>maxWidth&&word.isNotEmpty()){rows.add(word);word=w}else word=if(word.isEmpty())w else "$word $w"
                    while(paint.measureText(word)>maxWidth&&word.length>1){val n=paint.breakText(word,true,maxWidth,null).coerceAtLeast(1);rows.add(word.take(n));word=word.drop(n)}
                };rows.add(word);rows
            }
        }
        try{
            lines.chunked(42).forEachIndexed{i,part->
                val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,i+1).create());val c=page.canvas
                val heading=Paint(paint).apply{textSize=22f;typeface=Typeface.DEFAULT_BOLD}
                c.drawText("LIFTLOG  /  TRAINING REPORT",42f,48f,heading)
                part.forEachIndexed{j,l->c.drawText(l,42f,90f+j*lineHeight,paint)}
                c.drawText("Page ${i+1}",42f,810f,paint);doc.finishPage(page)
            }
            doc.writeTo(out)
        }finally{doc.close()}
    }
    fun graph(s:WorkoutSummary,out:OutputStream){
        val image=Bitmap.createBitmap(1200,800,Bitmap.Config.ARGB_8888)
        val c=Canvas(image);c.drawColor(Color.rgb(16,21,17))
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(241,245,239);textSize=44f;typeface=Typeface.DEFAULT_BOLD}
        c.drawText("LIFTLOG  /  DAILY VOLUME",55f,80f,p)
        p.textSize=25f;p.typeface=Typeface.DEFAULT;c.drawText("Completed sets · kg × reps",55f,130f,p)
        val data=s.days();val max=data.maxOfOrNull{it.volumeKg()}?.coerceAtLeast(1.0)?:1.0
        val base=650f;val height=450f;val step=1060f/data.size.coerceAtLeast(1)
        for(i in 0..4){val y=base-height*i/4;p.color=Color.rgb(60,75,64);p.strokeWidth=2f;c.drawLine(65f,y,1140f,y,p);p.color=Color.LTGRAY;p.textSize=18f;c.drawText(String.format(Locale.US,"%.0f",max*i/4),65f,y-5,p)}
        p.color=Color.rgb(198,243,107)
        data.forEachIndexed{i,d->val x=75+i*step;val h=(height*d.volumeKg()/max).toFloat();c.drawRect(x,base-h,x+(step-5).coerceAtLeast(1f),base,p)}
        p.color=Color.LTGRAY;p.textSize=23f
        val df=DateTimeFormatter.ofPattern("dd MMM yyyy")
        data.firstOrNull()?.let{c.drawText(Instant.ofEpochMilli(it.date()).atZone(ZoneId.systemDefault()).format(df),65f,700f,p)}
        data.lastOrNull()?.let{c.drawText(Instant.ofEpochMilli(it.date()).atZone(ZoneId.systemDefault()).format(df),945f,700f,p)}
        c.drawText(String.format(Locale.US,"Total volume: %,.1f kg-reps",s.volumeKg()),65f,755f,p)
        try{check(image.compress(Bitmap.CompressFormat.PNG,100,out)){"PNG export failed"}}finally{image.recycle()}
    }
}
