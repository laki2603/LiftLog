package io.liftlog.mobile

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.*

interface SpeechInput { fun listen(onText:(String)->Unit,onFailure:(String)->Unit); fun close() }
class AndroidSpeechInput(private val context:Context):SpeechInput {
    private var recognizer:SpeechRecognizer?=null
    override fun listen(onText:(String)->Unit,onFailure:(String)->Unit){
        close()
        val local=Build.VERSION.SDK_INT>=31&&SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if(!local&&!SpeechRecognizer.isRecognitionAvailable(context)){onFailure("Speech recognition is unavailable. Type your command instead.");return}
        try{
            recognizer=if(local&&Build.VERSION.SDK_INT>=31)SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
            recognizer!!.setRecognitionListener(object:RecognitionListener{
                override fun onReadyForSpeech(params:Bundle?){}
                override fun onBeginningOfSpeech(){}
                override fun onRmsChanged(rmsdB:Float){}
                override fun onBufferReceived(buffer:ByteArray?){}
                override fun onEndOfSpeech(){}
                override fun onError(error:Int){onFailure("Couldn't recognize speech ($error). Try again or type the command.")}
                override fun onResults(results:Bundle?){
                    val text=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if(text.isNullOrBlank())onFailure("No voice command recognized.") else onText(text)
                }
                override fun onPartialResults(partialResults:Bundle?){}
                override fun onEvent(eventType:Int,params:Bundle?){}
            })
            recognizer!!.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
                if(local)putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
            })
        } catch(e:Exception){onFailure("Speech unavailable: ${e.message?:"unknown error"}")}
    }
    override fun close(){recognizer?.destroy();recognizer=null}
}
