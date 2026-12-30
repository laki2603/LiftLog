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
    private val plan=dependencies.plan
    private val backupFiles=dependencies.backupFiles
    val defaultBackupSupported get()=backupFiles.supportsDefault
    var backupStatus by mutableStateOf(backupFiles.status());private set
    var backupIntro by mutableStateOf(if(prefs.getBoolean("backup_intro_done",false))"done" else "checking");private set
    var backupNotice by mutableStateOf("");private set
    var backupCandidate by mutableStateOf<BackupCandidate?>(null);private set
    var backupSaved by mutableStateOf<BackupFile?>(null);private set
    private fun backupData()=BackupData(workouts,reports,measurements,templates,custom,BackupPreferences(dark,pounds,autoRest,defaultRest))
    private suspend fun autoBackup(){
        if(backupIntro!="done"||!backupStatus.enabled)return
        try{val data=backupData();withContext(Dispatchers.IO){backupFiles.write(data,true)}}
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){/* Settings retains the last good backup and displays an error. */}
        finally{backupStatus=backupFiles.status()}
    }
    fun completeBackupIntro(enable:Boolean)=job{
        withContext(Dispatchers.IO){backupFiles.enable(enable)}
        backupStatus=backupFiles.status()
        prefs.edit().putBoolean("backup_intro_done",true).apply()
        backupIntro="done"
    }
    fun setAutoBackup(enable:Boolean)=job{
        withContext(Dispatchers.IO){backupFiles.enable(enable)};backupStatus=backupFiles.status()
    }
    fun useDefaultBackupFolder()=job{withContext(Dispatchers.IO){backupFiles.chooseDefault()};backupStatus=backupFiles.status()}
    fun chooseBackupFolder(uri:String,scan:Boolean)=job{
        withContext(Dispatchers.IO){backupFiles.chooseFolder(uri)};backupStatus=backupFiles.status()
        if(scan)scanBackupInternal(backupIntro!="done")
    }
    fun scanBackup()=job{scanBackupInternal(backupIntro!="done")}
    private suspend fun scanBackupInternal(startup:Boolean){
        if(startup)backupIntro="checking"
        val candidate=withContext(Dispatchers.IO){runCatching{backupFiles.detect()}.getOrNull()}
        if(candidate==null){
            if(startup){
                backupIntro=if(backupData().count>0)"existing" else "empty"
                backupNotice=if(backupData().count>0)"Your local data is retained. No other accessible backup was found." else "No accessible LiftLog backup detected. A backup from a previous installation may need to be selected in Files."
            }
            else message="No accessible valid backup found. Browse for a file or choose a backup folder."
        }else if(startup&&backupData().count==0){
            // Only restore automatically into a completely empty local database on first launch.
            backupIntro="restoring";backupNotice="Found "+candidate.file.name+". Restoring workout history and other saved data…"
            try{applyBackup(candidate,true)}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){backupIntro="empty";backupNotice="A backup was found but could not be restored. Check your history or browse for another copy."}
        }else {
            if(startup)backupIntro="existing"
            backupCandidate=candidate
        }
    }
    fun browseBackup(uri:String)=job{
        try{backupCandidate=withContext(Dispatchers.IO){backupFiles.inspect(uri)}}
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){message="This file is not a valid LiftLog backup or could not be opened. Choose another file."}
    }
    fun dismissBackupCandidate(){backupCandidate=null}
    fun restoreBackup(candidate:BackupCandidate)=job{
        try{applyBackup(candidate,backupIntro!="done");backupCandidate=null}
        catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){message="Restore could not be completed. Existing records are protected; check History or try another backup."}
    }
    private suspend fun applyBackup(candidate:BackupCandidate,startup:Boolean){
        val wasEmpty=backupData().count==0
        val b=candidate.document.data
        val result=withContext(Dispatchers.IO){repo.mergeBackup(b)}
        if(wasEmpty)b.preferences?.let{
            dark=it.dark;pounds=it.pounds;autoRest=it.autoRest;defaultRest=it.rest
            prefs.edit().putBoolean("dark",dark).putBoolean("pounds",pounds).putBoolean("autoRest",autoRest).putInt("rest",defaultRest).apply()
        }
        reload()
        if(activeId==null)returnToDraft()
        val summary="Restored ${result.workouts} workouts, ${result.reports} reports, ${result.measurements} measurements, ${result.templates} routines and ${result.custom} custom exercises. Existing IDs were kept."
        if(startup){backupNotice=summary;backupIntro="restored"}else message=summary
    }
    fun saveBackup(uri:String?=null)=job{
        val data=backupData()
        try{backupSaved=withContext(Dispatchers.IO){backupFiles.write(data,false,uri)};message="Backup saved and verified"}
        finally{backupStatus=backupFiles.status()}
    }
    fun dismissBackupSaved(){backupSaved=null}
    private fun preferencesChanged(){if(backupStatus.enabled)job{}}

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
    var voicePlan by mutableStateOf<SetCommandExecutor.Plan?>(null);private set
    var voiceProblem by mutableStateOf<String?>(null);private set
    private var voiceBase:Workout?=null
    private var voiceTarget:String?=null
    var preferSystemVoice by mutableStateOf(prefs.getBoolean("prefer_system_voice",false));private set
    fun useSystemVoice(value:Boolean){preferSystemVoice=value;prefs.edit().putBoolean("prefer_system_voice",value).apply()}
    var listening by mutableStateOf(false)
    var timer by mutableStateOf(timerStore.load());private set
    var dark by mutableStateOf(prefs.getBoolean("dark",true));private set
    var pounds by mutableStateOf(prefs.getBoolean("pounds",false));private set
    var autoRest by mutableStateOf(prefs.getBoolean("autoRest",true));private set
    var defaultRest by mutableIntStateOf(prefs.getInt("rest",90));private set
    var cloudUrl by mutableStateOf(cloudSettings.url);private set
    var connected by mutableStateOf(cloudSettings.token()!=null);private set
    var rangeDays by mutableIntStateOf(30)
    var aiMode by mutableStateOf(prefs.getString("ai_mode","Offline (Java)")?:"Offline (Java)");private set
    var planAccounts by mutableStateOf<List<ChatGptAccount>>(emptyList());private set
    var planAccount by mutableStateOf<ChatGptAccount?>(null);private set
    var planModels by mutableStateOf<List<PlanModel>>(emptyList());private set
    var planModel by mutableStateOf<String?>(null);private set
    var planBusy by mutableStateOf(false);private set
    var planWelcome by mutableStateOf(false);private set
    var planPending by mutableStateOf(false);private set
    fun chooseAiMode(mode:String){aiMode=mode;prefs.edit().putString("ai_mode",mode).apply()}
    fun selectPlanModel(slug:String){if(planModels.any{it.slug==slug})planModel=slug}
    fun dismissPlanWelcome(){planWelcome=false;prefs.edit().putBoolean("plan_welcome",true).apply()}
    private suspend fun reloadPlan(){
        val info=withContext(Dispatchers.IO){Triple(plan.accounts(),plan.selected(),plan.hasPendingRegistration)}
        planAccounts=info.first;planAccount=info.second;planPending=info.third
    }
    private fun planJob(block:suspend ()->Unit){
        if(planBusy)return
        planBusy=true
        viewModelScope.launch{
            try {block()}catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=if(e is IllegalStateException||e is IllegalArgumentException)e.message?:"ChatGPT operation failed" else "ChatGPT operation failed. Try browser mode."}
            finally{planBusy=false}
        }
    }
    private suspend fun loadPlanModels(){
        planModels=withContext(Dispatchers.IO){plan.models()};planModel=planModels.firstOrNull()?.slug
        if(planModels.isEmpty())message="No eligible ChatGPT models are currently available."
    }
    fun connectPlan(clientId:String?,openBrowser:(String)->Unit)=planJob{
        try{
            plan.signIn(clientId,openBrowser)
            reloadPlan()
            chooseAiMode("ChatGPT plan")
            if(!prefs.getBoolean("plan_welcome",false))planWelcome=true
            planModels=emptyList();planModel=null
            loadPlanModels()
            message="ChatGPT plan connected. Choose a model to create a report."
        }finally{reloadPlan()}
    }
    fun choosePlanAccount(clientId:String)=planJob{
        withContext(Dispatchers.IO){plan.select(clientId)};reloadPlan();planModels=emptyList();planModel=null
        if(planAccount?.connected==true)loadPlanModels()
    }
    fun refreshPlanModels()=planJob{loadPlanModels()}
    fun signOutPlan()=planJob{
        val revoked=withContext(Dispatchers.IO){plan.signOut()}
        reloadPlan();planModels=emptyList();planModel=null
        message=if(revoked)"ChatGPT signed out. Workout data retained." else "Local sign-out complete. Confirm revocation in Manage usage."
    }
    fun planReport(input:WorkoutSummary)=planJob{
        val model=planModel?:error("Load and select a ChatGPT model first")
        val result=withContext(Dispatchers.IO){ReportService(plan.reportProvider(model)).analyze(input)}
        // Serialize report persistence with other local database work.
        queue.withLock{storeReport(result);autoBackup()}
        message="ChatGPT report saved"
    }
    val active:Workout? get()=workouts.firstOrNull{it.id()==activeId}
    val draft:Workout? get()=workouts.firstOrNull{!it.finished()}
    /** Only an empty unfinished session can be discarded via Back. Completed work is never silently lost. */
    fun leaveSession(id:String,discard:Boolean=false)=job{
        val w=workouts.firstOrNull{it.id()==id}?:return@job
        require(activeId==id||activeId==null){"Session changed; reopen it to continue"}
        if(discard){
            require(w.canDiscardDraft()){"Only a draft with no completed sets can be discarded here"}
            withContext(Dispatchers.IO){repo.delete(id)}
            reload();updateTimer(timer.reset());message="Empty session discarded"
        }else if(!w.finished())message="Draft saved. Resume from Workout or History."
        activeId=null;selectedExerciseId=null;tab="Workout"
    }
    val catalog:List<ExerciseCatalog.Entry> get()=ExerciseCatalog.standard().entries()+custom.map{ExerciseCatalog.Entry(it.muscle,it.name,listOf(it.name.lowercase()))}
    init{job {
        reload()
        activeId=workouts.firstOrNull{!it.finished()}?.id()
        selectedExerciseId=active?.exercises()?.lastOrNull()?.id()
        try{reloadPlan()}catch(_:Exception){message="ChatGPT connection storage unavailable; offline logging is unaffected."}
        if(backupIntro!="done"){
            if(backupData().count>0){backupIntro="existing";backupNotice="Your existing workout data is already on this phone. No restore is needed."}
            else scanBackupInternal(true)
        }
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
                try{block();autoBackup()}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){message=e.message?:"Something went wrong"}finally{busy=false}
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
        require(draft==null){"Finish, resume or discard the existing draft first"}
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
        var w=active?:draft?:editor.start("$muscle day")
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
    fun configureRest(seconds:Int){require(seconds in 15..3600);defaultRest=seconds;prefs.edit().putInt("rest",seconds).apply();preferencesChanged()}
    fun updateAutoRest(value:Boolean){autoRest=value;prefs.edit().putBoolean("autoRest",value).apply();preferencesChanged()}
    fun updateDark(value:Boolean){dark=value;prefs.edit().putBoolean("dark",value).apply();preferencesChanged()}
    fun updatePounds(value:Boolean){pounds=value;prefs.edit().putBoolean("pounds",value).apply();preferencesChanged()}
    private fun voiceWorkout():Workout?=if(active?.finished()==true)draft else active?:draft
    private fun voiceExercise(w:Workout?):String?=if(w?.id()==activeId)selectedExerciseId else w?.exercises()?.lastOrNull()?.id()
    private fun isWorkoutCommand(c:VoiceCommand)=c.action() in listOf(VoiceCommand.Action.START,VoiceCommand.Action.ADD_EXERCISE,VoiceCommand.Action.RECORD_SET,VoiceCommand.Action.ADD_SET,VoiceCommand.Action.FINISH)
    fun parseVoice(s:String){
        listening=false
        val base=voiceWorkout()
        // Include custom exercises entered manually in the active session, not just the global catalog.
        val combined=ExerciseCatalog {catalog+base?.exercises().orEmpty().map{ExerciseCatalog.Entry(it.muscle(),it.name(),listOf(it.name().lowercase()))}}
        val c=RuleBasedVoiceParser(combined).parse(s)
        voiceBase=base;voiceTarget=voiceExercise(base);voicePlan=null;voiceProblem=null
        if(c.action()==VoiceCommand.Action.UNKNOWN)voiceProblem="Command not recognized. Edit the transcript or say ‘add exercise [name]’. No workout was changed."
        else if(isWorkoutCommand(c)){
            try{
                if(active?.finished()==true&&c.action()!=VoiceCommand.Action.START)throw IllegalArgumentException("Open an active workout before voice logging")
                voicePlan=setExecutor.prepare(base,voiceTarget,c)
            }catch(e:Exception){voiceProblem=e.message?:"Could not resolve the command"}
        }
        voicePreview=c
    }
    fun executeVoice(c:VoiceCommand,completed:Boolean)=job{
        require(voicePreview==c&&voiceProblem==null){"Review the command again before applying"}
        val reviewed=voicePlan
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
                val previous=voiceWorkout()
                val target=voiceExercise(previous)
                require(previous==voiceBase&&target==voiceTarget&&reviewed!=null&&setExecutor.prepare(previous,target,c)==reviewed){"Workout changed. Review the command again; nothing was overwritten."}
                val next=setExecutor.execute(previous,target,c,completed,defaultRest)
                persist(next)
                selectedExerciseId=when(reviewed.action()){
                    VoiceCommand.Action.ADD_EXERCISE->next.exercises().last().id()
                    VoiceCommand.Action.START->null
                    else->reviewed.exerciseId()?:target
                }
                if(completed&&next.completedSets()>(previous?.completedSets()?:0)&&autoRest)updateTimer(RestTimer.ready((next.exercises().firstOrNull{it.id()==selectedExerciseId}?.restSeconds()?:defaultRest).toLong()).start(now))
                if(next.finished()){updateTimer(timer.reset());tab="History"}else tab="Workout"
            }
        }
        message=reviewed?.let{p->when(p.action()){
            VoiceCommand.Action.ADD_EXERCISE->"Added ${p.exerciseName()} to ${p.workoutTitle()}"
            VoiceCommand.Action.RECORD_SET->"Saved ${p.exerciseName()} · set ${p.setNumber()}"
            VoiceCommand.Action.ADD_SET->"Added set ${p.setNumber()} to ${p.exerciseName()}"
            VoiceCommand.Action.START->"Started ${p.workoutTitle()}"
            VoiceCommand.Action.FINISH->"Workout finished"
            else->"Command applied"
        }}?:"Command applied"
    }
    fun summary():WorkoutSummary{
        val z=ZoneId.systemDefault();val end=LocalDate.now(z).plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val from=LocalDate.now(z).minusDays((rangeDays-1).toLong()).atStartOfDay(z).toInstant().toEpochMilli()
        return analytics.summarize(workouts,from,end)
    }
    fun prompt()=ReportPrompt.compose(summary())
    private suspend fun storeReport(r:AnalysisReport){withContext(Dispatchers.IO){repo.saveReport(ReportRow(UUID.randomUUID().toString(),r.provider(),r.createdAt(),r.content()))};reload()}
    fun localReport()=job{storeReport(ReportService(localProvider).analyze(summary()));message="Offline report saved"}
    fun importReport(text:String,provider:String="Imported AI report")=job{require(provider in setOf("Imported AI report","Imported ChatGPT report","Imported Gemini report"));storeReport(AnalysisReport(provider,System.currentTimeMillis(),text.trim()));message="Report saved"}
    fun deleteReport(id:String)=job{withContext(Dispatchers.IO){repo.deleteReport(id)};reload()}
    fun addMeasurement(weight:Double?,waist:Double?,notes:String)=job{
        require(weight!=null||waist!=null){"Enter a weight or measurement"}
        require(weight==null||weight.isFinite()&&weight in 1.0..1000.0);require(waist==null||waist.isFinite()&&waist in 1.0..500.0)
        withContext(Dispatchers.IO){repo.saveMeasurement(MeasurementRow(UUID.randomUUID().toString(),System.currentTimeMillis(),weight,waist,notes))};reload()
    }
    fun deleteMeasurement(id:String)=job{withContext(Dispatchers.IO){repo.deleteMeasurement(id)};reload()}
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
