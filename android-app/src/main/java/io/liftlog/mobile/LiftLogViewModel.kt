package io.liftlog.mobile

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.liftlog.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.*
import java.util.UUID

class LiftLogViewModel(app:Application,dependencies:MobileDependencies):AndroidViewModel(app){
    constructor(app:Application):this(app,MobileDependencies.create(app))
    private val repo:MobileStore=dependencies.store
    private val syncStore:SyncLocalStore=dependencies.syncStore
    private val editor=WorkoutEditor(TimeProvider.system())
    private val setExecutor=SetCommandExecutor(editor)
    private val analytics:AnalyticsEngine=LocalAnalytics(ZoneId.systemDefault())
    private val localProvider:AiProvider=OfflineReportProvider(TimeProvider.system())
    private val prefs=app.getSharedPreferences("preferences",0)
    private val timerStore=TimerStorage(app)
    private val alarm:TimerAlert=dependencies.timerAlert
    private val cloudSettings=CloudSettings(app)
    private val queue=Mutex()
    var workouts by mutableStateOf<List<Workout>>(emptyList());private set
    var reports by mutableStateOf<List<ReportRow>>(emptyList());private set
    var measurements by mutableStateOf<List<MeasurementRow>>(emptyList());private set
    var templates by mutableStateOf<List<TemplateRow>>(emptyList());private set
    var custom by mutableStateOf<List<CustomExerciseRow>>(emptyList());private set
    var activeId by mutableStateOf<String?>(null);private set
    var selectedExerciseId by mutableStateOf<String?>(null);private set
    var tab by mutableStateOf("Workout")
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf(true);private set
    var voicePreview by mutableStateOf<VoiceCommand?>(null)
    var listening by mutableStateOf(false)
    var timer by mutableStateOf(timerStore.load());private set
    var dark by mutableStateOf(prefs.getBoolean("dark",true));private set
    var pounds by mutableStateOf(prefs.getBoolean("pounds",false));private set
    var autoRest by mutableStateOf(prefs.getBoolean("autoRest",true));private set
    var defaultRest by mutableIntStateOf(prefs.getInt("rest",90));private set
    var cloudUrl by mutableStateOf(cloudSettings.url);private set
    var connected by mutableStateOf(cloudSettings.token()!=null);private set
    var rangeDays by mutableIntStateOf(30)
    val active:Workout? get()=workouts.firstOrNull{it.id()==activeId}
    val catalog:List<ExerciseCatalog.Entry> get()=ExerciseCatalog.standard().entries()+custom.map{ExerciseCatalog.Entry(it.muscle,it.name,listOf(it.name.lowercase()))}
    init{job {
        reload()
        activeId=workouts.firstOrNull{!it.finished()}?.id()
        selectedExerciseId=active?.exercises()?.lastOrNull()?.id()
    }}
    private suspend fun reload(){
        val data=withContext(Dispatchers.IO){repo.list()}
        workouts=data
        reports=withContext(Dispatchers.IO){repo.reports()}
        measurements=withContext(Dispatchers.IO){repo.measurements()}
        templates=withContext(Dispatchers.IO){repo.templates()}
        custom=withContext(Dispatchers.IO){repo.customExercises()}
    }
    private fun job(block:suspend ()->Unit) {
        viewModelScope.launch {
            queue.withLock {
                busy=true
                try{block()}catch(e:Exception){message=e.message?:"Something went wrong"}finally{busy=false}
            }
        }
    }
    private suspend fun persist(w:Workout){
        withContext(Dispatchers.IO){repo.save(w)}
        workouts=(workouts.filterNot{it.id()==w.id()}+w).sortedByDescending{it.startedAt()}
        activeId=w.id()
    }
    private fun change(fn:(Workout)->Workout)=job{val w=active?:throw IllegalStateException("Start a workout first");persist(fn(w))}
    fun start(title:String)=job{
        require(active==null||active!!.finished()){"Finish or continue the active workout first"}
        persist(editor.start(title));selectedExerciseId=null;tab="Workout"
    }
    fun repeat(w:Workout)=job{
        require(workouts.none{!it.finished()}){"Finish your active workout first"}
        persist(editor.repeat(w));selectedExerciseId=active?.exercises()?.lastOrNull()?.id();tab="Workout"
    }
    fun open(w:Workout){activeId=w.id();selectedExerciseId=w.exercises().firstOrNull()?.id();tab="Workout"}
    fun selectExercise(id:String){selectedExerciseId=id}
    fun returnToDraft(){val w=workouts.firstOrNull{!it.finished()};activeId=w?.id();selectedExerciseId=w?.exercises()?.lastOrNull()?.id()}
    fun editMeta(title:String,started:Long,notes:String)=change{editor.metadata(it,title,started,notes)}
    fun addExercise(muscle:String,name:String,count:Int,reps:Int?,reuse:Boolean)=job{
        var w=active?:editor.start("$muscle day")
        w=editor.addExercise(w,muscle,name,count,reps,null,defaultRest,"MANUAL")
        val e=w.exercises().last()
        if(reuse){
            val old=workouts.filter{it.id()!=w.id()}.flatMap{it.exercises()}.firstOrNull{it.name().equals(name,true)}
            if(old!=null){
                w=editor.editExercise(w,e.id()){x->x.withSets(x.sets().mapIndexed{i,s->val prev=old.sets().getOrNull(i);if(prev==null)s else WorkoutSet(s.id(),s.number(),prev.actualReps()?:prev.targetReps()?:s.targetReps(),prev.weightKg(),null,null,"TEMPLATE",prev.type(),null)})}
            }
        }
        persist(w);selectedExerciseId=e.id()
    }
    fun previous(name:String):WorkoutExercise?=workouts.filter{it.id()!=activeId}.flatMap{it.exercises()}.firstOrNull{it.name().equals(name,true)&&it.sets().any{it.completed()}}
    fun saveSet(e:WorkoutExercise,s:WorkoutSet,weight:Double?,reps:Int?,complete:Boolean,type:String,rir:Int?)=job{
        val w=active?:return@job
        persist(editor.updateSet(w,e.id(),s.number(),weight,reps,complete,"MANUAL",type,rir))
        if(complete&&!s.completed()&&!w.finished()&&autoRest)updateTimer(RestTimer.ready(e.restSeconds().toLong()).start(System.currentTimeMillis()))
    }
    fun addSet(eId:String)=change{editor.addSet(it,eId)}
    fun removeSet(eId:String,n:Int)=change{editor.removeSet(it,eId,n)}
    fun removeExercise(eId:String)=change{editor.removeExercise(it,eId)}
    fun editExercise(e:WorkoutExercise,rest:Int,notes:String)=change{editor.editExercise(it,e.id()){x->WorkoutExercise(x.id(),x.muscle(),x.name(),rest,notes,x.sets())}}
    fun finish()=job{val w=active?:return@job;persist(editor.finish(w));updateTimer(timer.reset());message="Workout saved · ${active?.completedSets()} sets";tab="History"}
    fun delete(w:Workout)=job{withContext(Dispatchers.IO){repo.delete(w.id())};reload();if(activeId==w.id())returnToDraft();message="Workout deleted"}
    fun addCustom(muscle:String,name:String)=job{require(name.isNotBlank());withContext(Dispatchers.IO){repo.saveCustomExercise(CustomExerciseRow(UUID.randomUUID().toString(),muscle,name.trim()))};reload();message="Saved custom exercise"}
    fun saveTemplate(name:String)=job{val w=active?:throw IllegalArgumentException("Open a workout");require(w.exercises().isNotEmpty());withContext(Dispatchers.IO){repo.saveTemplate(TemplateRow(UUID.randomUUID().toString(),name.ifBlank{w.title()},WorkoutJson.encode(w).toString()))};reload();message="Routine saved"}
    fun useTemplate(t:TemplateRow){try{repeat(WorkoutJson.decode(org.json.JSONObject(t.json)))}catch(e:Exception){message=e.message}}
    fun deleteTemplate(t:TemplateRow)=job{withContext(Dispatchers.IO){repo.deleteTemplate(t.id)};reload()}
    fun preset(name:String)=job{
        require(workouts.none{!it.finished()}){"Finish your active workout first"}
        val plan=when(name){
            "Push"->listOf("Bench Press","Incline Dumbbell Press","Overhead Press","Cable Pushdown")
            "Pull"->listOf("Lat Pulldown","Seated Row","Dumbbell Curl")
            "Legs"->listOf("Squat","Leg Press","Leg Curl","Calf Raise")
            "Upper"->listOf("Bench Press","Lat Pulldown","Overhead Press","Seated Row")
            else->listOf("Squat","Bench Press","Seated Row")
        }
        var w=editor.start("$name day")
        for(n in plan){val item=catalog.first{it.name()==n};w=editor.addExercise(w,item.muscle(),n,3,10,null,defaultRest,"TEMPLATE")}
        persist(w);selectedExerciseId=w.exercises().first().id();tab="Workout"
    }
    fun updateTimer(t:RestTimer){timer=t;timerStore.save(t);val end=t.deadlineMs();if(end!=null&&t.running(System.currentTimeMillis()))alarm.schedule(end) else alarm.cancel()}
    fun configureRest(seconds:Int){require(seconds in 15..3600);defaultRest=seconds;prefs.edit().putInt("rest",seconds).apply()}
    fun updateAutoRest(value:Boolean){autoRest=value;prefs.edit().putBoolean("autoRest",value).apply()}
    fun updateDark(value:Boolean){dark=value;prefs.edit().putBoolean("dark",value).apply()}
    fun updatePounds(value:Boolean){pounds=value;prefs.edit().putBoolean("pounds",value).apply()}
    fun parseVoice(s:String){
        listening=false
        val combined=ExerciseCatalog {catalog}
        voicePreview=RuleBasedVoiceParser(combined).parse(s)
    }
    fun executeVoice(c:VoiceCommand,completed:Boolean)=job{
        voicePreview=null
        val now=System.currentTimeMillis()
        when(c.action()){
            VoiceCommand.Action.TIMER_START->updateTimer(RestTimer.ready((c.seconds()?:defaultRest).toLong()).start(now))
            VoiceCommand.Action.TIMER_PAUSE->updateTimer(timer.pause(now))
            VoiceCommand.Action.TIMER_RESUME->updateTimer(timer.start(now))
            VoiceCommand.Action.TIMER_EXTEND->updateTimer(timer.extend((c.seconds()?:30).toLong(),now))
            VoiceCommand.Action.TIMER_RESET->updateTimer(timer.reset())
            VoiceCommand.Action.HISTORY->tab="History"
            VoiceCommand.Action.PROGRESS,VoiceCommand.Action.REPORT->tab="Progress"
            VoiceCommand.Action.NEXT->{val es=active?.exercises()?:emptyList();val i=es.indexOfFirst{it.id()==selectedExerciseId};selectedExerciseId=es.getOrNull(i+1)?.id()?:selectedExerciseId;tab="Workout"}
            VoiceCommand.Action.UNKNOWN->throw IllegalArgumentException("Command not recognized. Try a simpler phrase.")
            else->{
                if(active?.finished()==true&&c.action()!=VoiceCommand.Action.START) throw IllegalStateException("Open an active workout before using voice logging")
                val previous=if(active?.finished()==true)null else active
                val next=setExecutor.execute(previous,selectedExerciseId,c,completed)
                persist(next)
                if(c.action()==VoiceCommand.Action.ADD_EXERCISE)selectedExerciseId=next.exercises().last().id()
                if(completed&&next.completedSets()>(previous?.completedSets()?:0)&&autoRest)updateTimer(RestTimer.ready((next.exercises().firstOrNull{it.id()==selectedExerciseId}?.restSeconds()?:defaultRest).toLong()).start(now))
                if(next.finished()){updateTimer(timer.reset());tab="History"}else tab="Workout"
            }
        }
        message="Command applied"
    }
    fun summary():WorkoutSummary{
        val z=ZoneId.systemDefault();val end=LocalDate.now(z).plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val from=LocalDate.now(z).minusDays((rangeDays-1).toLong()).atStartOfDay(z).toInstant().toEpochMilli()
        return analytics.summarize(workouts,from,end)
    }
    fun prompt()=ReportPrompt.compose(summary())
    private suspend fun storeReport(r:AnalysisReport){withContext(Dispatchers.IO){repo.saveReport(ReportRow(UUID.randomUUID().toString(),r.provider(),r.createdAt(),r.content()))};reload()}
    fun localReport()=job{storeReport(ReportService(localProvider).analyze(summary()));message="Offline report saved"}
    fun importReport(text:String)=job{storeReport(AnalysisReport("Imported AI report",System.currentTimeMillis(),text.trim()));message="Report saved"}
    fun deleteReport(id:String)=job{withContext(Dispatchers.IO){repo.deleteReport(id)};reload()}
    fun addMeasurement(weight:Double?,waist:Double?,notes:String)=job{
        require(weight!=null||waist!=null){"Enter a weight or measurement"}
        require(weight==null||weight.isFinite()&&weight in 1.0..1000.0);require(waist==null||waist.isFinite()&&waist in 1.0..500.0)
        withContext(Dispatchers.IO){repo.saveMeasurement(MeasurementRow(UUID.randomUUID().toString(),System.currentTimeMillis(),weight,waist,notes))};reload()
    }
    fun deleteMeasurement(id:String)=job{withContext(Dispatchers.IO){repo.deleteMeasurement(id)};reload()}
    fun restore(text:String)=job{val count=withContext(Dispatchers.IO){repo.importNew(WorkoutJson.restore(text))};reload();message="Imported $count new workouts; matching IDs kept unchanged"}
    fun connect(url:String,user:String,password:String)=job{
        withContext(Dispatchers.IO){val token=CloudHttp(url,null).login(user,password);cloudSettings.save(url,token)}
        cloudUrl=url;connected=true;message="Backend connected"
    }
    fun disconnect(){cloudSettings.clear();connected=false;cloudUrl="";message="Signed out; local records retained"}
    private fun gateway():CloudGateway=CloudHttp(cloudUrl,cloudSettings.token()?:throw IllegalStateException("Sign in first"))
    fun sync()=job{
        val r=withContext(Dispatchers.IO){SyncService(syncStore,gateway()).sync()};reload();message="Sync: ${r.pushed} sent, ${r.pulled} received, ${r.conflicts} conflicts retained locally"
    }
    fun remoteReport()=job{
        val input=summary()
        val r=withContext(Dispatchers.IO){ReportService(RemoteAiProvider(gateway())).analyze(input)}
        storeReport(r);message="Backend report saved"
    }
}
