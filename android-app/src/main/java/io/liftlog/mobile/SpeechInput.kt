package io.liftlog.mobile

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.*

interface SpeechInput { fun listen(onText:(String)->Unit,onFailure:(String)->Unit); fun close() }

/** A generation is invalidated on cancellation; stale callbacks cannot complete another request. */
internal class SpeechAttempt {
    private var generation=0L
    private var retryUsed=false
    private var languageRetryUsed=false
    var active=false;private set
    fun start():Long { generation++;retryUsed=false;languageRetryUsed=false;active=true;return generation }
    fun owns(id:Long)=active&&generation==id
    fun retryBusy(id:Long):Boolean {
        if(!owns(id)||retryUsed)return false
        retryUsed=true
        return true
    }
    fun retryLanguage(id:Long):Boolean {
        if(!owns(id)||languageRetryUsed)return false
        languageRetryUsed=true
        return true
    }
    fun end(){generation++;active=false}
}
internal fun speechFailure(code:Int):String=when(code){
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY->"Speech service is busy. Wait a moment or try system voice."
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED->"The on-device recognizer does not support this English language. Try system voice."
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE->"The on-device English language model is unavailable or not downloaded. Try system voice or download English in your phone's speech settings."
    SpeechRecognizer.ERROR_AUDIO->"Microphone is unavailable. Close other apps using it."
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS->"Microphone permission is required."
    SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT->"No clear speech was recognized. Try again in a quieter place."
    SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT,SpeechRecognizer.ERROR_SERVER->"Speech service network or server unavailable."
    else->"Speech recognition could not complete (error $code)."
}

/** Main-thread, single-flight recognizer. Free resources at every terminal callback and before retry. */
class AndroidSpeechInput(private val context:Context):SpeechInput {
    private val handler=Handler(Looper.getMainLooper())
    private val attempt=SpeechAttempt()
    private var recognizer:SpeechRecognizer?=null
    private var pending:Runnable?=null
    private var timeout:Runnable?=null
    private var lastRelease=0L
    private fun release(cancel:Boolean){
        timeout?.let{handler.removeCallbacks(it)};timeout=null
        val old=recognizer
        recognizer=null
        if(old!=null){
            if(cancel)runCatching{old.cancel()}
            runCatching{old.destroy()}
            lastRelease=SystemClock.elapsedRealtime()
        }
    }
    override fun listen(onText:(String)->Unit,onFailure:(String)->Unit){
        if(attempt.active)return
        val id=attempt.start()
        fun finish(text:String?,failure:String?){
            if(!attempt.owns(id))return
            attempt.end()
            pending?.let{handler.removeCallbacks(it)};pending=null
            release(false)
            if(!text.isNullOrBlank())onText(text)else onFailure(failure?:"No voice command recognized.")
        }
        fun begin(language:String){
            if(!attempt.owns(id))return
            pending=null
            try{
                val local=Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                if(!local||Build.VERSION.SDK_INT<31){
                    finish(null,"On-device recognition is unavailable. You can use the system voice service instead.");return
                }
                val engine=SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                recognizer=engine
                engine.setRecognitionListener(object:RecognitionListener{
                    private fun current()=attempt.owns(id)&&recognizer===engine
                    override fun onReadyForSpeech(params:Bundle?){}
                    override fun onBeginningOfSpeech(){}
                    override fun onRmsChanged(rmsdB:Float){}
                    override fun onBufferReceived(buffer:ByteArray?){}
                    override fun onEndOfSpeech(){}
                    override fun onError(error:Int){
                        // Post after the service callback returns. A bounded retry is still part of this tap.
                        handler.post{
                            if(current()){
                                if(error==SpeechRecognizer.ERROR_RECOGNIZER_BUSY&&attempt.retryBusy(id)){
                                    release(true)
                                    pending=Runnable{begin(language)}.also{handler.postDelayed(it,850)}
                                }else if(error in listOf(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)&&language!="en-US"&&attempt.retryLanguage(id)){
                                    // An installed on-device engine does not guarantee an installed en-IN model.
                                    release(true)
                                    pending=Runnable{begin("en-US")}.also{handler.postDelayed(it,650)}
                                }else finish(null,speechFailure(error))
                            }
                        }
                    }
                    override fun onResults(results:Bundle?){
                        val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        handler.post{if(current())finish(text,null)}
                    }
                    override fun onPartialResults(partialResults:Bundle?){}
                    override fun onEvent(eventType:Int,params:Bundle?){}
                })
                timeout=Runnable{if(attempt.owns(id)&&recognizer===engine){release(true);finish(null,"Speech input timed out. Try again.")}}.also{handler.postDelayed(it,30_000)}
                engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                })
            }catch(_:Exception){release(true);finish(null,"Speech service unavailable. Try system voice or type.")}
        }
        val delay=(650-(SystemClock.elapsedRealtime()-lastRelease)).coerceAtLeast(0)
        if(delay==0L)begin("en-IN")else pending=Runnable{begin("en-IN")}.also{handler.postDelayed(it,delay)}
    }
    override fun close(){
        attempt.end()
        pending?.let{handler.removeCallbacks(it)};pending=null
        release(true)
    }
}
