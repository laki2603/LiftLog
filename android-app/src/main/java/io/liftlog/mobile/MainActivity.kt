package io.liftlog.mobile

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.liftlog.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val lime=Color(0xFFC6F36B)
private val darkTheme=darkColorScheme(primary=lime,onPrimary=Color(0xFF202B0D),background=Color(0xFF101511),surface=Color(0xFF171E19),surfaceVariant=Color(0xFF26302A),onSurface=Color(0xFFF1F5EF),onSurfaceVariant=Color(0xFFB0BDAF),outline=Color(0xFF526354))
private val lightTheme=lightColorScheme(primary=Color(0xFF496B00),onPrimary=Color.White,background=Color(0xFFF5F7F1),surface=Color.White,surfaceVariant=Color(0xFFE3EBDD),onSurface=Color(0xFF182118))
private val muscles=listOf("Chest","Back","Legs","Shoulders","Biceps","Triceps","Core","Other")
class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{
        val vm:LiftLogViewModel=viewModel()
        MaterialTheme(colorScheme=if(vm.dark)darkTheme else lightTheme){LiftLogApp(vm)}
    }}
}
private fun fmt(n:Double):String=if(n%1.0==0.0)String.format(Locale.US,"%,.0f",n) else String.format(Locale.US,"%,.1f",n)
private fun dateTime(epoch:Long):String=Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd MMM yyyy • h:mm a"))
private fun clock(epoch:Long):String=Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
private fun timeText(ms:Long):String{val s=(ms.coerceAtLeast(0)+999)/1000;return if(s>=3600)String.format(Locale.US,"%d:%02d:%02d",s/3600,s/60%60,s%60)else String.format(Locale.US,"%02d:%02d",s/60,s%60)}
private fun displayWeight(w:Double?,lbs:Boolean):String=w?.let{fmt(if(lbs)it/0.45359237 else it)}?:""
private fun inputWeight(w:String,lbs:Boolean):Double?=w.trim().takeIf{it.isNotEmpty()}?.let{val n=it.toDoubleOrNull()?:throw IllegalArgumentException("Invalid weight");if(lbs)Math.round(n*0.45359237*100.0)/100.0 else n}

@Composable private fun LiftLogApp(vm:LiftLogViewModel){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val speech=remember{AndroidSpeechInput(context)}
    val snackbar=remember{SnackbarHostState()}
    var typed by remember{mutableStateOf(false)}
    var commandText by remember{mutableStateOf("")}
    var voiceFailure by remember{mutableStateOf<String?>(null)}
    var rememberSystemVoice by remember{mutableStateOf(true)}
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(250)}}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(speech,lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){speech.close();vm.listening=false}}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer);speech.close();vm.listening=false}
    }
    LaunchedEffect(vm.message){vm.message?.let{snackbar.showSnackbar(it);vm.message=null}}

    val systemVoice=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        vm.listening=false
        val recognized=result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if(result.resultCode==Activity.RESULT_OK&&!recognized.isNullOrBlank())vm.parseVoice(recognized)
        else if(result.resultCode==Activity.RESULT_OK)voiceFailure="No speech returned by the system service."
    }
    fun launchSystemVoice(){
        speech.close();vm.listening=false;voiceFailure=null
        try{systemVoice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
            putExtra(RecognizerIntent.EXTRA_PROMPT,"Say your LiftLog command")
        })}catch(_:Exception){vm.message="System voice is unavailable. Type your command instead.";typed=true}
    }
    fun listen(){if(!vm.listening){vm.listening=true;speech.listen({vm.parseVoice(it)},{vm.listening=false;voiceFailure=it})}}
    val mic=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){if(it)listen() else vm.message="Microphone permission denied. You can type commands."}
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){vm.message=if(it)"Timer alerts enabled" else "Timer works in the app without notifications"}
    var savePayload by remember{mutableStateOf("")}
    val backup=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->uri?.let{vm.saveBackup(it.toString())}}
    val csv=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->uri?.let{scope.launch{try{withContext(Dispatchers.IO){context.contentResolver.openOutputStream(it)?.use{o->o.write(savePayload.toByteArray())}?:error("Could not open destination")};vm.message="CSV exported"}catch(e:Exception){vm.message=e.message}}}}
    val restore=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->uri?.let{vm.browseBackup(it.toString())}}
    var scanFolder by remember{mutableStateOf(false)}
    val backupFolder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->uri?.let{vm.chooseBackupFolder(it.toString(),scanFolder)}}
    fun browseBackup(){restore.launch(arrayOf("application/json","text/plain","application/octet-stream","*/*"))}
    fun chooseFolder(scan:Boolean){scanFolder=scan;backupFolder.launch(null)}
    fun saveCopy(){backup.launch("LiftLog-backup-"+LocalDate.now()+".json")}
    var pdfText by remember{mutableStateOf("")}
    val pdf=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->uri?.let{scope.launch{try{withContext(Dispatchers.IO){context.contentResolver.openOutputStream(it)?.use{o->ReportExport.pdf(pdfText,o)}?:error("Could not open destination")};vm.message="Report PDF exported"}catch(e:Exception){vm.message=e.message}}}}
    val png=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri->uri?.let{scope.launch{try{val summary=vm.summary();withContext(Dispatchers.IO){context.contentResolver.openOutputStream(it)?.use{o->ReportExport.graph(summary,o)}?:error("Could not open destination")};vm.message="Chart PNG exported"}catch(e:Exception){vm.message=e.message}}}}
    Scaffold(snackbarHost={SnackbarHost(snackbar)},containerColor=MaterialTheme.colorScheme.background,
        topBar={Surface(color=MaterialTheme.colorScheme.background){Column(Modifier.statusBarsPadding().padding(horizontal=20.dp,vertical=9.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(40.dp).background(lime,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){Text("LL",color=Color(0xFF202B0D),fontWeight=FontWeight.Black,fontSize=18.sp)}
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)){Text("LIFTLOG",fontSize=20.sp,fontWeight=FontWeight.Black,letterSpacing=1.sp);Text(clock(now)+" • OFFLINE",fontSize=10.sp,letterSpacing=.4.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1)}
                TextButton(onClick={typed=true}){Text("Command")}
                FilledIconButton(onClick={if(vm.listening){speech.close();vm.listening=false}else if(vm.preferSystemVoice)launchSystemVoice()else if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)listen()else mic.launch(Manifest.permission.RECORD_AUDIO)}){Icon(if(vm.listening)Icons.Default.Close else Icons.Default.Mic,"Voice command")}
            }
            if(vm.busy)LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            if(vm.listening)Text("Listening… tap the microphone to stop",color=MaterialTheme.colorScheme.primary,fontSize=12.sp)
        }}},
        bottomBar={NavigationBar(containerColor=MaterialTheme.colorScheme.surface){
            listOf("Workout" to Icons.Default.FitnessCenter,"History" to Icons.Default.DateRange,"Progress" to Icons.Default.ShowChart,"Settings" to Icons.Default.Settings).forEach{(name,icon)->
                NavigationBarItem(selected=vm.tab==name,onClick={vm.tab=name},icon={Icon(icon,name)},label={Text(name)})
            }
        }}
    ){padding->
        Box(Modifier.fillMaxSize().padding(padding)){
            when(vm.tab){
                "Workout"->WorkoutScreen(vm,now)
                "History"->HistoryScreen(vm)
                "Progress"->ProgressScreen(vm,onPdf={pdfText=it;pdf.launch("LiftLog-report.pdf")},onPng={png.launch("LiftLog-volume.png")})
                else->SettingsScreen(vm,notification={if(Build.VERSION.SDK_INT>=33)notifications.launch(Manifest.permission.POST_NOTIFICATIONS)else vm.message="Timer alerts use the system notification channel"},exportBackup={vm.saveBackup()},saveCopy={saveCopy()},exportCsv={savePayload=WorkoutJson.csv(vm.workouts);csv.launch("LiftLog-workouts.csv")},importBackup={browseBackup()},chooseFolder={chooseFolder(false)},findFolder={chooseFolder(true)})
            }
        }
    }
    BackupRecoveryDialogs(vm,onBrowse={browseBackup()},onFindFolder={chooseFolder(true)},onSetupFolder={chooseFolder(false)})
    voiceFailure?.let{error->AlertDialog(onDismissRequest={voiceFailure=null},title={Text("Voice input")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text(error+" System voice uses your device speech service and may send audio over the internet.")
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(rememberSystemVoice,{rememberSystemVoice=it});Text("Use system voice for future microphone taps")}
    }},confirmButton={Button({vm.useSystemVoice(rememberSystemVoice);launchSystemVoice()}){Text("Try system voice")}},dismissButton={TextButton({voiceFailure=null;typed=true}){Text("Type instead")}})}
    if(typed)AlertDialog(onDismissRequest={typed=false},title={Text("Workout command")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Say or type: chest day, bench press, 15 reps, 3 sets, first set 20 kg.")
        OutlinedTextField(commandText,{commandText=it},label={Text("Command")},modifier=Modifier.fillMaxWidth())
    }},confirmButton={Button(onClick={typed=false;vm.parseVoice(commandText)},enabled=commandText.isNotBlank()){Text("Preview")}},dismissButton={TextButton(onClick={typed=false}){Text("Cancel")}})
    vm.voicePreview?.let{c->
        val plan=vm.voicePlan
        val action=plan?.action()?:c.action()
        val logAction=action in listOf(VoiceCommand.Action.ADD_EXERCISE,VoiceCommand.Action.RECORD_SET)
        var done by remember(c){mutableStateOf(c.completion())}
        val problem=vm.voiceProblem
        AlertDialog(onDismissRequest={vm.voicePreview=null},title={Text("Review command")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(c.transcript(),color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if(problem==null)action.name.replace('_',' ') else "CHECK COMMAND",fontWeight=FontWeight.Bold)
            if(problem!=null)Text(problem,color=MaterialTheme.colorScheme.error)
            if(plan!=null){
                Text("Workout: "+plan.workoutTitle())
                plan.exerciseName()?.let{Text("Exercise: "+it,fontWeight=FontWeight.Bold)}
                plan.plannedSets()?.let{Text("Planned sets: $it (new exercise)")}
                if(logAction||action==VoiceCommand.Action.ADD_SET)plan.setNumber()?.let{Text("Set $it")}
                plan.previousSet()?.let{old->
                    if(old.weightKg()!=null||old.actualReps()!=null)Text("Existing draft: "+(old.weightKg()?.let{fmt(it)+" kg"}?:"no weight")+" · "+(old.actualReps()?.toString()?:"no")+" recorded reps. Apply will update this numbered set.")
                }
            }
            c.reps()?.let{Text("Reps: $it")};c.weightKg()?.let{Text("Weight: ${fmt(it)} kg")};c.seconds()?.let{Text("Timer: $it seconds")}
            if(logAction&&problem==null){Row(verticalAlignment=Alignment.CenterVertically){Checkbox(done,{done=it});Text("Mark this set completed")};Text("Confirm only sets you actually performed. Existing completed sets are protected.") }
            TextButton({commandText=c.transcript();vm.voicePreview=null;typed=true}){Text("Edit command")}
        }},confirmButton={Button(onClick={vm.executeVoice(c,done)},enabled=problem==null&&c.action()!=VoiceCommand.Action.UNKNOWN&&!vm.busy){Text("Apply")}},dismissButton={TextButton(onClick={vm.voicePreview=null}){Text("Cancel")}})
    }
}

@Composable private fun Panel(content:@Composable ColumnScope.()->Unit){
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable private fun PageTitle(title:String,subtitle:String){
    Column{Text(title,fontSize=30.sp,fontWeight=FontWeight.Black,letterSpacing=(-0.9).sp);Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)}
}
@Composable private fun SectionTitle(text:String){Text(text,fontWeight=FontWeight.Bold,fontSize=19.sp)}
@Composable private fun ActionRow(title:String,subtitle:String,onClick:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){Text(title,fontWeight=FontWeight.SemiBold);Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        Icon(Icons.Default.KeyboardArrowRight,null)
    }
}
@Composable private fun Metric(label:String,value:String,modifier:Modifier=Modifier){
    Column(modifier){Text(label,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium);Text(value,fontWeight=FontWeight.Black,fontSize=25.sp,color=MaterialTheme.colorScheme.primary)}
}
@Composable private fun WorkoutScreen(vm:LiftLogViewModel,now:Long){
    val current=vm.active
    var title by remember{mutableStateOf("")}
    var addDialog by remember{mutableStateOf(false)}
    var editMeta by remember{mutableStateOf(false)}
    var finish by remember{mutableStateOf(false)}
    var saveRoutine by remember{mutableStateOf(false)}
    var routineName by remember{mutableStateOf("")}
    var leave by remember{mutableStateOf<Workout?>(null)}
    fun goBack(){current?.let{if(it.finished())vm.leaveSession(it.id())else leave=it}}
    BackHandler(enabled=current!=null){if(!vm.busy)goBack()}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        if(current==null){
            item{PageTitle("Make today count.","Start from scratch or load a routine.")}
            val draft=vm.draft
            if(draft!=null){
                item{Panel{
                    SectionTitle("Unfinished workout")
                    Text(draft.title());Text("${draft.completedSets()} completed sets • ${dateTime(draft.startedAt())}")
                    Button({vm.open(draft)},Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Resume workout")}
                    if(draft.canDiscardDraft())OutlinedButton({leave=draft},Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Discard empty session")}
                }}
            }else{
            item{Panel{
                Text("START WORKOUT",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                OutlinedTextField(title,{title=it},modifier=Modifier.fillMaxWidth(),label={Text("Workout name (optional)")},singleLine=true)
                Button({vm.start(title.ifBlank{"Workout"})},Modifier.fillMaxWidth(),enabled=!vm.busy){Icon(Icons.Default.PlayArrow,null);Spacer(Modifier.width(8.dp));Text("Start session")}
            }}
            item{SectionTitle("Quick routines")}
            item{Panel{
                listOf("Push","Pull","Legs","Upper","Full body").forEach{n->ActionRow("$n day","Create a session with planned sets"){vm.preset(n)}}
            }}
            if(vm.templates.isNotEmpty()){
                item{SectionTitle("Saved routines")}
                items(vm.templates,key={it.id}){t->Panel{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(t.name,fontWeight=FontWeight.Bold);Text("Reusable workout plan",style=MaterialTheme.typography.bodySmall)};TextButton({vm.useTemplate(t)}){Text("Start")};IconButton({vm.deleteTemplate(t)}){Icon(Icons.Default.Delete,"Delete routine")}}}}
            }
            vm.workouts.firstOrNull{it.finished()}?.let{last->item{Panel{SectionTitle("Repeat previous");Text(last.title());OutlinedButton({vm.repeat(last)},Modifier.fillMaxWidth()){Text("Repeat sets and weights")}}}}
            }
        }else{
            item{Row(verticalAlignment=Alignment.CenterVertically){
                IconButton({goBack()},enabled=!vm.busy){Icon(Icons.Default.ArrowBack,"Back to workout start")}
                Column(Modifier.weight(1f)){PageTitle(current.title(),dateTime(current.startedAt()))}
            }}
            item{Panel{
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Text(if(current.finished())"SAVED SESSION" else "ACTIVE SESSION",color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
                    TextButton({editMeta=true}){Text("Edit date / notes")}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Metric("Duration",timeText((current.endedAt()?:now)-current.startedAt()),Modifier.weight(1f))
                    Metric("Sets",current.completedSets().toString(),Modifier.weight(.7f))
                    Metric("Volume",fmt(current.volume()),Modifier.weight(1f))
                }
                LinearProgressIndicator(progress={val total=current.exercises().sumOf{it.sets().size};if(total==0)0f else current.completedSets().toFloat()/total},modifier=Modifier.fillMaxWidth())
                TextButton({goBack()},enabled=!vm.busy){Text(if(current.finished())"Back to workout start" else "Leave session")}
            }}
            item{RestTimerPanel(vm,now)}
            item{Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){SectionTitle("Exercises");Spacer(Modifier.weight(1f));FilledTonalButton({addDialog=true}){Icon(Icons.Default.Add,null);Text("Add")}}}
            if(current.exercises().isEmpty())item{Panel{Text("No exercises yet.");Text("Add your first exercise or use a voice command.",color=MaterialTheme.colorScheme.onSurfaceVariant)}}
            items(current.exercises(),key={it.id()}){e->ExercisePanel(vm,e)}
            item{Panel{
                OutlinedButton({routineName=current.title();saveRoutine=true},Modifier.fillMaxWidth()){Text("Save as routine")}
                if(!current.finished())Button({finish=true},Modifier.fillMaxWidth(),enabled=current.completedSets()>0&&!vm.busy){Text("Finish workout")}
                else OutlinedButton({vm.repeat(current)},Modifier.fillMaxWidth()){Text("Repeat this workout")}
            }}
        }
        item{Spacer(Modifier.height(12.dp))}
    }
    leave?.let{w->
        val empty=w.canDiscardDraft()
        AlertDialog(onDismissRequest={leave=null},title={Text("Leave ${w.title()}?")},
            text={Text(if(empty)"Keep this draft to resume later, or discard the session if you started it by mistake. No completed sets have been recorded." else "Your recorded sets are saved. Keep this draft and resume it later, or continue the current workout.")},
            confirmButton={TextButton({leave=null;vm.leaveSession(w.id())}){Text("Keep draft")}},
            dismissButton={Row{if(empty)TextButton({leave=null;vm.leaveSession(w.id(),true)}){Text("Discard")};TextButton({leave=null}){Text("Continue")}}})
    }
    if(addDialog)AddExerciseDialog(vm,onClose={addDialog=false})
    if(current!=null&&editMeta)SessionEditDialog(current,{editMeta=false}){n,t,notes->vm.editMeta(n,t,notes);editMeta=false}
    if(finish)AlertDialog(onDismissRequest={finish=false},title={Text("Finish workout?")},text={Text("Completed sets are counted. Any planned sets stay uncompleted in history.")},confirmButton={Button({finish=false;vm.finish()}){Text("Finish")}},dismissButton={TextButton({finish=false}){Text("Continue workout")}})
    if(saveRoutine)AlertDialog(onDismissRequest={saveRoutine=false},title={Text("Save routine")},text={OutlinedTextField(routineName,{routineName=it},label={Text("Name")})},confirmButton={Button({vm.saveTemplate(routineName);saveRoutine=false}){Text("Save")}},dismissButton={TextButton({saveRoutine=false}){Text("Cancel")}})
}
@Composable private fun RestTimerPanel(vm:LiftLogViewModel,now:Long){
    val timer=vm.timer;val left=timer.left(now);val active=timer.running(now)
    var custom by remember{mutableStateOf(false)}
    var secs by remember{mutableStateOf(vm.defaultRest.toString())}
    val c=MaterialTheme.colorScheme
    Panel{
        Row(verticalAlignment=Alignment.CenterVertically){Text("REST TIMER",style=MaterialTheme.typography.labelMedium,color=c.primary);Spacer(Modifier.weight(1f));Text(if(active)"RUNNING" else if(timer.deadlineMs()!=null&&left==0L)"COMPLETE" else "READY / PAUSED",style=MaterialTheme.typography.labelSmall)}
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(110.dp),contentAlignment=Alignment.Center){
                Canvas(Modifier.fillMaxSize()){
                    val stroke=Stroke(8.dp.toPx(),cap=StrokeCap.Round)
                    val pad=5.dp.toPx();val d=Size(size.width-pad*2,size.height-pad*2)
                    drawArc(c.surfaceVariant,-90f,360f,false,Offset(pad,pad),d,style=stroke)
                    val frac=(left.toFloat()/timer.durationMs().coerceAtLeast(1)).coerceIn(0f,1f)
                    drawArc(c.primary,-90f,360*frac,false,Offset(pad,pad),d,style=stroke)
                }
                Text(timeText(left),fontSize=25.sp,fontWeight=FontWeight.Black)
            }
            Column(Modifier.weight(1f).padding(start=14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                Button({vm.updateTimer(if(active)timer.pause(now) else timer.start(now))},Modifier.fillMaxWidth()){Text(if(active)"Pause" else "Start / resume")}
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    OutlinedButton({vm.updateTimer(timer.reset())},Modifier.weight(1f),contentPadding=PaddingValues(horizontal=5.dp)){Text("Reset",fontSize=12.sp)}
                    OutlinedButton({try{vm.updateTimer(timer.extend(30,now))}catch(e:Exception){vm.message=e.message}},Modifier.weight(1f),contentPadding=PaddingValues(horizontal=5.dp)){Text("+30s",fontSize=12.sp)}
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf(60,90,120,180).forEach{n->FilterChip(selected=timer.durationMs()==n*1000L,onClick={vm.updateTimer(RestTimer.ready(n.toLong()))},label={Text("${n}s")},modifier=Modifier.weight(1f))}
        }
        TextButton({custom=true}){Text("Custom duration")}
    }
    if(custom)AlertDialog(onDismissRequest={custom=false},title={Text("Custom rest (seconds)")},text={OutlinedTextField(secs,{secs=it},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)},confirmButton={Button({try{val n=secs.toLong();vm.updateTimer(RestTimer.ready(n));custom=false}catch(e:Exception){vm.message="Use 1–3600 seconds"} }){Text("Set")}},dismissButton={TextButton({custom=false}){Text("Cancel")}})
}
@Composable private fun ExercisePanel(vm:LiftLogViewModel,e:WorkoutExercise){
    var remove by remember{mutableStateOf(false)};var edit by remember{mutableStateOf(false)}
    var rest by remember(e.id(),e.restSeconds()){mutableStateOf(e.restSeconds().toString())}
    var notes by remember(e.id(),e.notes()){mutableStateOf(e.notes())}
    Panel{
        Row(Modifier.fillMaxWidth().clickable{vm.selectExercise(e.id())},verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(e.muscle().uppercase(Locale.ROOT),fontSize=10.sp,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold);Text(e.name(),fontSize=20.sp,fontWeight=FontWeight.Bold);Text("${e.restSeconds()}s rest • ${e.sets().count{it.completed()}}/${e.sets().size} sets",style=MaterialTheme.typography.bodySmall)}
            if(vm.selectedExerciseId==e.id())Text("VOICE",fontSize=10.sp,color=MaterialTheme.colorScheme.primary)
            IconButton({edit=true}){Icon(Icons.Default.Edit,"Edit exercise")}
            IconButton({remove=true}){Icon(Icons.Default.Delete,"Remove exercise")}
        }
        vm.previous(e.name())?.let{p->if(p.sets().any{it.completed()})Text("Previous: "+p.sets().filter{it.completed()}.joinToString(" • "){"${displayWeight(it.weightKg(),vm.pounds)} × ${it.actualReps()}"},style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        if(e.notes().isNotBlank())Text(e.notes(),style=MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text("SET",Modifier.width(34.dp),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if(vm.pounds)"LB" else "KG",Modifier.weight(1f),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("REPS",Modifier.weight(1f),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("LOG",Modifier.width(65.dp),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        e.sets().forEach{s->key(s.id()){SetEditor(vm,e,s)}}
        OutlinedButton({vm.addSet(e.id())},Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Text("Add set")}
    }
    if(remove)AlertDialog(onDismissRequest={remove=false},title={Text("Remove exercise?")},text={Text("All sets in this exercise will be removed from this session.")},confirmButton={Button({vm.removeExercise(e.id());remove=false}){Text("Remove")}},dismissButton={TextButton({remove=false}){Text("Cancel")}})
    if(edit)AlertDialog(onDismissRequest={edit=false},title={Text("Exercise settings")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(rest,{rest=it},label={Text("Rest seconds")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        OutlinedTextField(notes,{notes=it},label={Text("Exercise notes")})
    }},confirmButton={Button({val n=rest.toIntOrNull();if(n!=null&&n in 15..3600){vm.editExercise(e,n,notes);edit=false}else vm.message="Rest must be 15–3600 seconds"}){Text("Save")}},dismissButton={TextButton({edit=false}){Text("Cancel")}})
}
@Composable private fun SetEditor(vm:LiftLogViewModel,e:WorkoutExercise,s:WorkoutSet){
    var weight by remember(s.weightKg(),vm.pounds){mutableStateOf(s.weightKg()?.let{if(vm.pounds)String.format(Locale.US,"%.2f",it/0.45359237)else it.toString()}?:"")}
    var reps by remember(s.actualReps(),s.targetReps()){mutableStateOf((s.actualReps()?:s.targetReps())?.toString()?:"")}
    var type by remember(s.type()){mutableStateOf(s.type())};var rir by remember(s.rir()){mutableStateOf(s.rir()?.toString()?:"")}
    var advanced by remember{mutableStateOf(false)}
    fun save(done:Boolean){
        try{val w=inputWeight(weight,vm.pounds);val r=reps.trim().takeIf{it.isNotEmpty()}?.toInt() 
            if(done&&(w==null||r==null))throw IllegalArgumentException("Enter weight and reps; use 0 for bodyweight")
            val effort=rir.trim().takeIf{it.isNotEmpty()}?.toInt()
            vm.saveSet(e,s,w,r,done,type,effort)
        }catch(ex:Exception){vm.message=ex.message?:"Invalid set"}
    }
    Column(Modifier.fillMaxWidth().background(if(s.completed())MaterialTheme.colorScheme.primary.copy(alpha=.08f)else MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.35f),RoundedCornerShape(12.dp)).padding(7.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
            Text(s.number().toString().padStart(2,'0'),Modifier.width(25.dp),fontWeight=FontWeight.Bold,color=if(s.completed())MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            OutlinedTextField(weight,{weight=it},Modifier.weight(1f),singleLine=true,placeholder={Text("0")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
            OutlinedTextField(reps,{reps=it},Modifier.weight(1f),singleLine=true,placeholder={Text("—")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
            FilledTonalIconButton({save(true)},enabled=!vm.busy){Icon(if(s.completed())Icons.Default.CheckCircle else Icons.Default.Check,if(s.completed())"Save completed set" else "Complete set")}
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            TextButton({save(s.completed())}){Text("Save",fontSize=12.sp)}
            TextButton({advanced=!advanced}){Text(if(advanced)"Less" else "Options",fontSize=12.sp)}
            Spacer(Modifier.weight(1f));if(s.completed())Text("Logged",fontSize=11.sp,color=MaterialTheme.colorScheme.primary)
        }
        if(advanced){
            Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("WORKING","WARMUP","DROP").forEach{v->FilterChip(selected=type==v,onClick={type=v},label={Text(v.lowercase().replaceFirstChar{it.uppercase()})})}}
            OutlinedTextField(rir,{rir=it},label={Text("RIR (optional 0–10)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,modifier=Modifier.fillMaxWidth())
            Row{if(s.completed())TextButton({save(false)}){Text("Undo completion")};TextButton({vm.removeSet(e.id(),s.number())}){Text("Remove set",color=MaterialTheme.colorScheme.error)}}
        }
    }
}
@Composable private fun AddExerciseDialog(vm:LiftLogViewModel,onClose:()->Unit){
    var muscle by remember{mutableStateOf("Chest")};var name by remember{mutableStateOf("")};var sets by remember{mutableStateOf("3")};var reps by remember{mutableStateOf("12")};var reuse by remember{mutableStateOf(true)}
    val results=vm.catalog.filter{(it.muscle()==muscle||name.isNotBlank())&&(name.isBlank()||it.name().contains(name,true))}.take(6)
    AlertDialog(onDismissRequest=onClose,title={Text("Add exercise")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        DropdownChoice("Muscle",muscle,muscles){muscle=it;name=""}
        OutlinedTextField(name,{name=it},label={Text("Exercise or custom name")},singleLine=true,modifier=Modifier.fillMaxWidth())
        results.forEach{entry->TextButton({name=entry.name();muscle=entry.muscle()},Modifier.fillMaxWidth()){Text(entry.name(),Modifier.weight(1f));Text(entry.muscle(),style=MaterialTheme.typography.labelSmall)}}
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(sets,{sets=it},Modifier.weight(1f),label={Text("Sets")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
            OutlinedTextField(reps,{reps=it},Modifier.weight(1f),label={Text("Target reps")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        }
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(reuse,{reuse=it});Text("Use previous weights and reps if available")}
    }},confirmButton={Button({val n=sets.toIntOrNull();val r=reps.takeIf{it.isNotBlank()}?.toIntOrNull();if(n==null||n !in 1..100||(reps.isNotBlank()&&(r==null||r !in 1..1000))){vm.message="Enter valid sets and repetitions"}else{vm.addExercise(muscle,name,n,r,reuse);onClose()}},enabled=name.isNotBlank()){Text("Add exercise")}},dismissButton={TextButton(onClose){Text("Cancel")}})
}
@Composable private fun DropdownChoice(label:String,value:String,options:List<String>,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Box{OutlinedButton({expanded=true},Modifier.fillMaxWidth()){Text("$label: $value",Modifier.weight(1f));Icon(Icons.Default.ArrowDropDown,null)}
        DropdownMenu(expanded,{expanded=false}){options.forEach{v->DropdownMenuItem(text={Text(v)},onClick={expanded=false;select(v)})}}}
}
@Composable private fun SessionEditDialog(w:Workout,close:()->Unit,save:(String,Long,String)->Unit){
    val context=LocalContext.current
    var title by remember{mutableStateOf(w.title())};var notes by remember{mutableStateOf(w.notes())};var time by remember{mutableLongStateOf(w.startedAt())}
    AlertDialog(onDismissRequest=close,title={Text("Session details")},text={Column(verticalArrangement=Arrangement.spacedBy(9.dp)){
        OutlinedTextField(title,{title=it},label={Text("Workout name")})
        OutlinedButton({
            val z=Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
            DatePickerDialog(context,{_,year,month,day->time=LocalDate.of(year,month+1,day).atTime(z.toLocalTime()).atZone(z.zone).toInstant().toEpochMilli()},z.year,z.monthValue-1,z.dayOfMonth).show()
        }){Text(dateTime(time).substringBefore(" • "))}
        OutlinedButton({
            val z=Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
            TimePickerDialog(context,{_,h,m->time=z.toLocalDate().atTime(h,m).atZone(z.zone).toInstant().toEpochMilli()},z.hour,z.minute,false).show()
        }){Text(clock(time))}
        OutlinedTextField(notes,{notes=it},label={Text("Workout notes")})
    }},confirmButton={Button({save(title,time,notes)},enabled=title.isNotBlank()){Text("Save")}},dismissButton={TextButton(close){Text("Cancel")}})
}
@Composable private fun HistoryScreen(vm:LiftLogViewModel){
    var filter by remember{mutableStateOf("")};var deleting by remember{mutableStateOf<Workout?>(null)}
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{PageTitle("Workout history","Every session, every set.")}
        item{OutlinedTextField(filter,{filter=it},Modifier.fillMaxWidth(),label={Text("Search workout or exercise")},singleLine=true)}
        val list=vm.workouts.filter{it.title().contains(filter,true)||it.exercises().any{e->e.name().contains(filter,true)}}
        if(list.isEmpty())item{Panel{Text("No matching workouts yet.");Text("Your saved sessions appear here.",color=MaterialTheme.colorScheme.onSurfaceVariant)}}
        items(list,key={it.id()}){w->Panel{
            Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(w.title(),fontSize=20.sp,fontWeight=FontWeight.Bold);Text(dateTime(w.startedAt()),style=MaterialTheme.typography.bodySmall)};Text(if(w.finished())"SAVED" else "DRAFT",fontSize=11.sp,color=MaterialTheme.colorScheme.primary)}
            Text("${w.exercises().size} exercises  •  ${w.completedSets()} completed sets  •  ${fmt(w.volume())} kg-reps",style=MaterialTheme.typography.bodyMedium)
            Text(w.exercises().joinToString(" · "){it.name()},color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){Button({vm.open(w)},Modifier.weight(1f)){Text("Open")};OutlinedButton({vm.repeat(w)},Modifier.weight(1f),enabled=w.finished()){Text("Repeat")};IconButton({deleting=w}){Icon(Icons.Default.Delete,"Delete workout")}}
        }}
    }
    deleting?.let{w->AlertDialog(onDismissRequest={deleting=null},title={Text("Delete ${w.title()}?")},text={Text("This removes the session locally and marks it for deletion on the next optional sync.")},confirmButton={Button({vm.delete(w);deleting=null}){Text("Delete")}},dismissButton={TextButton({deleting=null}){Text("Cancel")}})}
}
@Composable private fun ProgressScreen(vm:LiftLogViewModel,onPdf:(String)->Unit,onPng:()->Unit){
    val context=LocalContext.current
    val s=remember(vm.workouts,vm.rangeDays,LocalDate.now()){vm.summary()}
    var confirmPlan by remember{mutableStateOf<WorkoutSummary?>(null)}
    var paste by remember{mutableStateOf(false)};var pasted by remember{mutableStateOf("")};var confirmRemote by remember{mutableStateOf(false)}
    var measure by remember{mutableStateOf(false)};var bw by remember{mutableStateOf("")};var waist by remember{mutableStateOf("")}
    var focused by remember{mutableStateOf("")}
    fun copyPrompt(handoff:ReportHandoff?){
        val prompt=handoff?.prompt(vm.summary())?:vm.prompt()
        val open=handoff?.destination()
        context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LiftLog analysis",prompt))
        vm.message="Summary prompt copied. Paste it into the AI chat you choose."
        if(open!=null)try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(open)))}catch(_:Exception){}
    }
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{PageTitle("Your progress","Real data. No invented results.")}
        item{Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(1,7,30,90,365).forEach{d->FilterChip(vm.rangeDays==d,{vm.rangeDays=d},{Text(if(d==1)"Today" else "${d}d")})}}}
        item{Panel{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){Metric("Sessions",s.workouts().toString(),Modifier.weight(1f));Metric("Completed sets",s.sets().toString(),Modifier.weight(1f))}
            HorizontalDivider(color=MaterialTheme.colorScheme.outline.copy(alpha=.25f))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){Metric("Volume (kg-reps)",fmt(s.volumeKg()),Modifier.weight(1f));Metric("Training time","${s.durationMinutes()}m",Modifier.weight(1f))}
        }}
        s.insights()?.let{a->item{AdvancedProgressPanel(a)}}
        item{Panel{
            SectionTitle("Volume by training day")
            if(s.days().isEmpty())Text("Complete a set to see your volume chart.",color=MaterialTheme.colorScheme.onSurfaceVariant) else {
                ChartBars(s.days().map{it.volumeKg()})
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(dateTime(s.days().first().date()).substringBefore(" • "),style=MaterialTheme.typography.labelSmall);Text(dateTime(s.days().last().date()).substringBefore(" • "),style=MaterialTheme.typography.labelSmall)}
                OutlinedButton(onPng,Modifier.fillMaxWidth()){Text("Export chart PNG")}
            }
        }}
        item{Panel{
            SectionTitle("Muscle distribution • all completed sets")
            val total=s.muscleSets().values.sum().coerceAtLeast(1)
            if(s.muscleSets().isEmpty())Text("No completed sets.")
            s.muscleSets().entries.sortedByDescending{it.value}.forEach{(m,n)->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(m);Text("$n sets")};LinearProgressIndicator(progress={n.toFloat()/total},Modifier.fillMaxWidth().height(9.dp))}
        }}
        item{Panel{
            SectionTitle("Strength by exercise")
            if(s.exercises().isEmpty())Text("Log workouts to unlock exercise history.") else{
                val names=s.exercises().map{it.name()+" • "+it.muscle()}
                val selected=focused.takeIf{it in names}?:names.first()
                DropdownChoice("Exercise",selected,names){focused=it}
                val e=s.exercises()[names.indexOf(selected)]
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){Metric("Top load",fmt(e.maxWeight())+" kg",Modifier.weight(1f));Metric("Reps at top",e.bestRepsAtMax().toString(),Modifier.weight(1f))}
                if(e.estimated1Rm()!=null)Text("Estimated 1RM: ${fmt(e.estimated1Rm()!!)} kg (Epley, non-warm-up sets up to 10 reps)",style=MaterialTheme.typography.bodySmall)
                if(e.previousBestWeight()!=null&&e.maxWeight()>e.previousBestWeight()!!)Text("New highest load in this period",color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
                if(e.points().size>=2){ChartLine(e.points().map{it.weight()});Text("Session maximum external load; equally spaced recorded sessions. Compare repetitions and technique.",style=MaterialTheme.typography.bodySmall)}
                s.insights()?.trends()?.firstOrNull{it.name().equals(e.name(),true)&&it.muscle().equals(e.muscle(),true)}?.let{t->
                    HorizontalDivider()
                    Text("Matched ${t.matchedReps()} repetitions • ${t.sessions()} working-set sessions",fontWeight=FontWeight.Bold)
                    Text("${fmt(t.firstLoad())} → ${fmt(t.latestLoad())} kg")
                    t.lastThreeAverage()?.let{Text("Last 3 matched-session mean: ${fmt(it)} kg")}
                    t.priorThreeAverage()?.let{Text("Prior 3 mean: ${fmt(it)} kg")}
                    if(t.flatRecentLoad())Text("Recent 4 matched loads stayed within 1% across at least 14 days. Review context; not proof of a strength plateau.",style=MaterialTheme.typography.bodySmall)
                    Text("Load at the same rep count is a strength proxy; effort and technique are not controlled.",style=MaterialTheme.typography.bodySmall)
                }
                if(e.points().size<2)Text("Add more comparable sessions to see the trend.",style=MaterialTheme.typography.bodySmall)
            }
        }}
        item{Panel{
            SectionTitle("Analysis provider")
            val modes=if(vm.connected)listOf("Offline (Java)","ChatGPT plan","Gemini (browser)","ChatGPT (browser)","Configured backend") else listOf("Offline (Java)","ChatGPT plan","Gemini (browser)","ChatGPT (browser)")
            val mode=vm.aiMode.takeIf{it in modes}?:modes.first()
            DropdownChoice("Generate report using",mode,modes){vm.chooseAiMode(it)}
            when(mode){
                "Offline (Java)"->{
                    Text("Verified workout statistics and rule-based insights, unlimited and offline.",style=MaterialTheme.typography.bodyMedium)
                    Button({vm.localReport()},Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Generate offline analysis")}
                }
                "ChatGPT plan"->{
                    PlanAccountControls(vm)
                    if(vm.planAccount?.connected==true){
                        Text("Using ChatGPT plan • eligible usage counts against your plan or available credits.",style=MaterialTheme.typography.bodySmall)
                        val labels=vm.planModels.map{it.label+" ("+it.slug+")"}
                        if(labels.isNotEmpty()){
                            val selected=vm.planModels.indexOfFirst{it.slug==vm.planModel}.coerceAtLeast(0)
                            DropdownChoice("Model",labels[selected],labels){value->vm.selectPlanModel(vm.planModels[labels.indexOf(value)].slug)}
                        }
                        Button({confirmPlan=s},Modifier.fillMaxWidth(),enabled=vm.planModel!=null&&!vm.planBusy&&s.sets()>0){Text("Generate with ChatGPT")}
                    }
                    OutlinedButton({copyPrompt(ChatGptHandoff())},Modifier.fillMaxWidth()){Text("Use ChatGPT browser instead")}
                }
                "Gemini (browser)"->{
                    Text("Use your Google email in the official Gemini chat. Consumer Google sign-in does not authorize an embedded Gemini API. Paste the summary there, then paste the answer back.",style=MaterialTheme.typography.bodyMedium)
                    Button({copyPrompt(GeminiHandoff())},Modifier.fillMaxWidth()){Text("Copy summary & open Gemini")}
                }
                "ChatGPT (browser)"->{
                    Text("Use your signed-in account in the official ChatGPT chat, then paste the answer back.",style=MaterialTheme.typography.bodyMedium)
                    Button({copyPrompt(ChatGptHandoff())},Modifier.fillMaxWidth()){Text("Copy summary & open ChatGPT")}
                }
                "Configured backend"->{
                    Text("Use the provider configured on your HTTPS server. API billing and quota depend on that configuration.",style=MaterialTheme.typography.bodyMedium)
                    Button({confirmRemote=true},Modifier.fillMaxWidth()){Text("Generate via backend")}
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton({copyPrompt(null)},Modifier.weight(1f)){Text("Copy prompt")};OutlinedButton({paste=true},Modifier.weight(1f)){Text("Paste report")}}
            Text("External AI is optional. Only the summary (exercise names, date range and aggregate statistics) is shared when you request it. No automatic paid fallback.",style=MaterialTheme.typography.bodySmall)
        }}
        if(vm.reports.isNotEmpty())item{SectionTitle("Saved reports")}
        items(vm.reports,key={it.id}){r->Panel{
            Text(r.provider,fontWeight=FontWeight.Bold);Text(dateTime(r.createdAt),style=MaterialTheme.typography.labelSmall);Text(r.content,style=MaterialTheme.typography.bodyMedium)
            Row{TextButton({onPdf(r.provider+"\n"+dateTime(r.createdAt)+"\n\n"+r.content)}){Text("Export PDF")};TextButton({vm.deleteReport(r.id)}){Text("Delete")}}
        }}
        item{Panel{
            Row(verticalAlignment=Alignment.CenterVertically){SectionTitle("Body measurements");Spacer(Modifier.weight(1f));TextButton({measure=true}){Text("Add")}}
            if(vm.measurements.isEmpty())Text("Optionally record body weight or waist measurements.",style=MaterialTheme.typography.bodySmall)
            val weights=vm.measurements.asReversed().mapNotNull{it.weightKg}
            if(weights.size>=2)ChartLine(weights)
            vm.measurements.take(10).forEach{m->Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(dateTime(m.date));Text(listOfNotNull(m.weightKg?.let{"${fmt(it)} kg"},m.waistCm?.let{"${fmt(it)} cm waist"}).joinToString(" • "),style=MaterialTheme.typography.bodySmall)};IconButton({vm.deleteMeasurement(m.id)}){Icon(Icons.Default.Delete,"Delete measurement")}}}
        }}
    }
    if(paste)AlertDialog(onDismissRequest={paste=false},title={Text("Save analysis from AI")},text={OutlinedTextField(pasted,{pasted=it},label={Text("Paste report text")},minLines=5,modifier=Modifier.heightIn(max=300.dp))},confirmButton={Button({vm.importReport(pasted,when(vm.aiMode){"Gemini (browser)"->"Imported Gemini report";"ChatGPT (browser)","ChatGPT plan"->"Imported ChatGPT report";else->"Imported AI report"});pasted="";paste=false},enabled=pasted.isNotBlank()){Text("Save")}},dismissButton={TextButton({paste=false}){Text("Cancel")}})
    confirmPlan?.let{input->AlertDialog(onDismissRequest={confirmPlan=null},title={Text("Generate with your ChatGPT plan?")},text={Text("Send the selected-period aggregated workout summary to OpenAI using the account you connected. Eligible usage is counted against your ChatGPT plan or available credits. You can manage limits in ChatGPT settings. No API-key fallback is enabled.")},confirmButton={Button({confirmPlan=null;vm.planReport(input)}){Text("Send summary")}},dismissButton={TextButton({confirmPlan=null}){Text("Cancel")}})}
    if(confirmRemote)AlertDialog(onDismissRequest={confirmRemote=false},title={Text("Share workout summary?")},text={Text("The configured backend may pass aggregate statistics to its AI provider. It does not include your notes or personal identifiers. No paid fallback is enabled by the app.")},confirmButton={Button({confirmRemote=false;vm.remoteReport()}){Text("Send summary")}},dismissButton={TextButton({confirmRemote=false}){Text("Cancel")}})
    if(measure)AlertDialog(onDismissRequest={measure=false},title={Text("Record measurement")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedTextField(bw,{bw=it},label={Text("Body weight (kg)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        OutlinedTextField(waist,{waist=it},label={Text("Waist (cm)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
    }},confirmButton={Button({if((bw.isNotBlank()&&bw.toDoubleOrNull()==null)||(waist.isNotBlank()&&waist.toDoubleOrNull()==null))vm.message="Enter valid numbers" else {vm.addMeasurement(bw.toDoubleOrNull(),waist.toDoubleOrNull(),"");measure=false;bw="";waist=""}}){Text("Save")}},dismissButton={TextButton({measure=false}){Text("Cancel")}})
}
@Composable private fun AdvancedProgressPanel(a:TrainingInsights){
    Panel{
        SectionTitle("Period comparison")
        Text("Current selection vs preceding equal-length period")
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Metric("Training days",a.current().activeDays().toString(),Modifier.weight(1f))
            Metric("Previous period",a.previous().activeDays().toString(),Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Metric("Current volume",fmt(a.current().externalVolume()),Modifier.weight(1f))
            Metric("Previous volume",fmt(a.previous().externalVolume()),Modifier.weight(1f))
        }
        if(a.previous().externalVolume()>0)Text(String.format(Locale.US,"Recorded external volume change: %+.1f%%",(a.current().externalVolume()/a.previous().externalVolume()-1)*100))
        else Text("No nonzero prior logged volume; percent change unavailable.",style=MaterialTheme.typography.bodySmall)
        Text("${a.current().nonWarmupSets()} non-warm-up sets • ${a.current().warmupSets()} warm-up sets")
        val average=a.current().averageRir()
        if(average!=null)Text("Mean recorded RIR: ${fmt(average)} (${a.current().rirSamples()} non-warm-up sets)")
        else Text("No effort (RIR) values recorded.")
        if(a.weeks().size>=2){
            HorizontalDivider()
            SectionTitle("Weekly volume")
            ChartBars(a.weeks().map{it.externalVolume()})
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text(dateTime(a.weeks().first().monday()).substringBefore(" • "),style=MaterialTheme.typography.labelSmall)
                Text(dateTime(a.weeks().last().monday()).substringBefore(" • "),style=MaterialTheme.typography.labelSmall)
            }
            Text("Calendar weeks, including weeks with zero logged volume; first/last week may be partial.",style=MaterialTheme.typography.bodySmall)
        }
        if(a.nonWarmupMuscleSets().isNotEmpty()){
            HorizontalDivider()
            SectionTitle("Non-warm-up sets by muscle")
            val total=a.nonWarmupMuscleSets().values.sum().coerceAtLeast(1)
            a.nonWarmupMuscleSets().entries.sortedByDescending{it.value}.forEach{(m,n)->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(m);Text("$n • "+String.format(Locale.US,"%.0f%%",100.0*n/total))}
                LinearProgressIndicator(progress={n.toFloat()/total},Modifier.fillMaxWidth().height(7.dp))
            }
            Text("Distribution of logged primary muscles, not a diagnosis of imbalance.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable private fun PlanAccountControls(vm:LiftLogViewModel){
    val context=LocalContext.current
    fun open(url:String){try{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}catch(_:Exception){vm.message="Could not open browser"}}
    val account=vm.planAccount
    Text("Connect your existing eligible ChatGPT account in the system browser. LiftLog never asks for your AI password or API key.",style=MaterialTheme.typography.bodySmall)
    if(vm.planAccounts.isNotEmpty()&&!vm.planBusy){
        val selected=account?.label?:vm.planAccounts.first().label
        DropdownChoice("ChatGPT account",selected,vm.planAccounts.map{it.label}){label->vm.choosePlanAccount(vm.planAccounts.first{it.label==label}.clientId)}
    }
    if(account?.connected==true){
        Text("Connected: "+account.email,color=MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton({vm.refreshPlanModels()},Modifier.weight(1f),enabled=!vm.planBusy){Text("Load models")}
            OutlinedButton({vm.signOutPlan()},Modifier.weight(1f),enabled=!vm.planBusy){Text("Sign out")}
        }
    }else Button({vm.connectPlan(account?.clientId,::open)},Modifier.fillMaxWidth(),enabled=!vm.planBusy){Text("Continue with ChatGPT")}
    if(vm.planAccounts.isNotEmpty())TextButton({vm.connectPlan(null,::open)},enabled=!vm.planBusy){Text(if(vm.planPending)"Retry pending connection" else "Add another ChatGPT account")}
    if(vm.planBusy){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Connecting or processing. After browser consent, return to LiftLog.",style=MaterialTheme.typography.bodySmall)}
    TextButton({open("https://chatgpt.com/settings/usage")}){Text("Manage usage")}
    if(vm.planWelcome)AlertDialog(onDismissRequest={vm.dismissPlanWelcome()},title={Text("Using your ChatGPT plan")},text={Text("Eligible LiftLog requests use your ChatGPT plan or available credits. Review limits in Manage usage. Your workout data remains local until you choose to generate a report.")},confirmButton={Button({vm.dismissPlanWelcome()}){Text("Got it")}})
}
@Composable private fun ChartBars(data:List<Double>){
    val c=MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(140.dp)){
        val max=data.maxOrNull()?.coerceAtLeast(1.0)?:1.0; val gap=4.dp.toPx()
        val step=size.width/data.size.coerceAtLeast(1); val bw=(step-gap).coerceAtLeast(1f)
        repeat(4){i->val y=size.height*i/3;drawLine(c.outline.copy(alpha=.2f),Offset(0f,y),Offset(size.width,y),1f)}
        data.forEachIndexed{i,v->val h=(v/max*size.height).toFloat();drawRect(c.primary,Offset(i*step+gap/2,size.height-h),Size(bw,h))}
    }
}
@Composable private fun ChartLine(data:List<Double>){
    val c=MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(130.dp)){
        if(data.size<2)return@Canvas
        val min=data.minOrNull()?:0.0;val max=data.maxOrNull()?:1.0;val range=(max-min).coerceAtLeast(1.0);val pad=6.dp.toPx()
        val points=data.mapIndexed{i,v->Offset(pad+(size.width-2*pad)*i/(data.size-1),size.height-pad-((v-min)/range*(size.height-2*pad)).toFloat())}
        points.zipWithNext().forEach{(a,b)->drawLine(c.primary,a,b,3.dp.toPx(),StrokeCap.Round)}
        points.forEach{drawCircle(c.primary,4.dp.toPx(),it)}
    }
}
@Composable private fun SettingsScreen(vm:LiftLogViewModel,notification:()->Unit,exportBackup:()->Unit,saveCopy:()->Unit,exportCsv:()->Unit,importBackup:()->Unit,chooseFolder:()->Unit,findFolder:()->Unit){
    var url by remember(vm.cloudUrl){mutableStateOf(vm.cloudUrl)};var user by remember{mutableStateOf("owner")};var pass by remember{mutableStateOf("")};var rest by remember(vm.defaultRest){mutableStateOf(vm.defaultRest.toString())}
    var confirmAutoBackup by remember{mutableStateOf(false)}
    var custom by remember{mutableStateOf(false)};var group by remember{mutableStateOf("Chest")};var name by remember{mutableStateOf("")};var confirmSync by remember{mutableStateOf(false)}
    LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{PageTitle("Settings","Make LiftLog yours.")}
        item{Panel{
            SectionTitle("Workout preferences")
            SettingToggle("Dark theme",vm.dark,vm::updateDark);SettingToggle("Pounds (lb) display",vm.pounds,vm::updatePounds);SettingToggle("Start rest after completed set",vm.autoRest,vm::updateAutoRest)
            Row(verticalAlignment=Alignment.CenterVertically){OutlinedTextField(rest,{rest=it},Modifier.weight(1f),label={Text("Default rest (seconds)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number));TextButton({val n=rest.toIntOrNull();if(n!=null&&n in 15..3600)vm.configureRest(n) else vm.message="Use 15–3600 seconds"}){Text("Save")}}
            OutlinedButton(notification,Modifier.fillMaxWidth()){Text("Enable timer notifications")}
        }}
        item{Panel{
            SectionTitle("Voice input")
            SettingToggle("Use system voice",vm.preferSystemVoice,vm::useSystemVoice)
            Text("System voice may send audio over the internet. Turn this off to try on-device English recognition first. You can always type a command.",style=MaterialTheme.typography.bodySmall)
        }}
        item{Panel{SectionTitle("Exercise library");Text("${vm.catalog.size} exercises available");Button({custom=true},Modifier.fillMaxWidth()){Text("Create custom exercise")};vm.custom.forEach{Text("${it.name} • ${it.muscle}")}}}
        item{Panel{
            SectionTitle("Backup & restore")
            val status=vm.backupStatus
            SettingToggle("Automatic local backup",status.enabled){enabled->
                if(enabled)confirmAutoBackup=true else vm.setAutoBackup(false)
            }
            Text("Location",fontWeight=FontWeight.Bold)
            Text(status.destination,style=MaterialTheme.typography.bodyMedium)
            status.latest?.let{file->
                Text("Last verified backup"+(status.lastTime?.let{" • "+dateTime(it)}?:""),style=MaterialTheme.typography.labelMedium)
                Text(file.location,style=MaterialTheme.typography.bodySmall)
            }?:Text("No backup saved by this installation yet.",style=MaterialTheme.typography.bodySmall)
            status.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            Button(exportBackup,Modifier.fillMaxWidth(),enabled=!vm.busy&&(vm.defaultBackupSupported||status.hasFolder)){Text("Back up now")}
            OutlinedButton(saveCopy,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Save backup as…")}
            OutlinedButton(chooseFolder,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Choose backup folder")}
            if(vm.defaultBackupSupported&&status.hasFolder)TextButton({vm.useDefaultBackupFolder()},enabled=!vm.busy){Text("Use default Downloads/LiftLog")}
            HorizontalDivider()
            OutlinedButton({vm.scanBackup()},Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Find existing backups")}
            OutlinedButton(findFolder,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Browse backup folder")}
            OutlinedButton(importBackup,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Browse & restore backup file")}
            OutlinedButton(exportCsv,Modifier.fillMaxWidth()){Text("Export workout CSV")}
            Text("Full JSON includes workouts, reports, routines, measurements and workout preferences. No passwords or tokens. The latest 3 automatic copies created here are retained; manual files are never rotated. Keep the shared backup folder private.",style=MaterialTheme.typography.bodySmall)
        }}
        item{Panel{
            SectionTitle("Optional cloud backend")
            Text("Skip this for fully offline use. Use your own HTTPS server. Your workout data stays local until you choose Sync.",style=MaterialTheme.typography.bodySmall)
            if(vm.connected){Text("Connected to ${vm.cloudUrl}",color=MaterialTheme.colorScheme.primary);Button({confirmSync=true},Modifier.fillMaxWidth()){Text("Sync now")};OutlinedButton({vm.disconnect()},Modifier.fillMaxWidth()){Text("Disconnect")}}
            else{
                OutlinedTextField(url,{url=it},label={Text("HTTPS backend URL")},singleLine=true,modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri))
                OutlinedTextField(user,{user=it},label={Text("Username")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(pass,{pass=it},label={Text("Password")},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
                Button({vm.connect(url.trim(),user,pass);pass=""},Modifier.fillMaxWidth(),enabled=url.startsWith("https://")&&pass.isNotBlank()&&!vm.busy){Text("Connect backend")}
            }
        }}
        item{Panel{SectionTitle("AI account");PlanAccountControls(vm)}}
        item{Panel{SectionTitle("About LiftLog");Text("Version "+BuildConfig.VERSION_NAME+" • Java domain • Offline first");Text("No mandatory subscription. AI sharing and optional server costs depend on the configured provider.",style=MaterialTheme.typography.bodySmall)}}
    }
    if(confirmAutoBackup)AlertDialog(onDismissRequest={confirmAutoBackup=false},title={Text("Enable automatic backups?")},text={Text("LiftLog will save local JSON after data changes and keep the latest three automatic copies in "+vm.backupStatus.destination+". These files contain personal workout data in readable JSON. No cloud upload by LiftLog.")},confirmButton={Button({confirmAutoBackup=false;if(vm.defaultBackupSupported||vm.backupStatus.hasFolder)vm.setAutoBackup(true)else chooseFolder()}){Text(if(vm.defaultBackupSupported||vm.backupStatus.hasFolder)"Enable" else "Choose folder")}},dismissButton={TextButton({confirmAutoBackup=false}){Text("Cancel")}})
    if(custom)AlertDialog(onDismissRequest={custom=false},title={Text("Custom exercise")},text={Column{DropdownChoice("Muscle",group,muscles){group=it};OutlinedTextField(name,{name=it},label={Text("Exercise name")})}},confirmButton={Button({vm.addCustom(group,name);custom=false;name=""},enabled=name.isNotBlank()){Text("Save")}},dismissButton={TextButton({custom=false}){Text("Cancel")}})
    if(confirmSync)AlertDialog(onDismissRequest={confirmSync=false},title={Text("Sync workout history?")},text={Text("Your workout records and notes will be sent to the configured backend. Conflicting changes are kept locally and reported.")},confirmButton={Button({confirmSync=false;vm.sync()}){Text("Sync")}},dismissButton={TextButton({confirmSync=false}){Text("Cancel")}})
}
@Composable private fun SettingToggle(title:String,on:Boolean,change:(Boolean)->Unit){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(title,Modifier.weight(1f));Switch(on,change)}}

@Composable private fun BackupRecoveryDialogs(vm:LiftLogViewModel,onBrowse:()->Unit,onFindFolder:()->Unit,onSetupFolder:()->Unit){
    val candidate=vm.backupCandidate
    if(candidate!=null){
        val data=candidate.document.data
        AlertDialog(onDismissRequest={if(!vm.busy)vm.dismissBackupCandidate()},title={Text("Restore LiftLog backup?")},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(candidate.file.name,fontWeight=FontWeight.Bold)
                Text(candidate.file.location,style=MaterialTheme.typography.bodySmall)
                candidate.document.createdAt?.let{Text("Created "+dateTime(it))}
                Text("${data.workouts.size} workouts • ${data.reports.size} reports • ${data.measurements.size} measurements • ${data.templates.size} routines • ${data.custom.size} custom exercises")
                if(candidate.document.legacy)Text("Older backup: workout history and sets only.")
                Text("New records are added. Existing IDs are not overwritten; workout preferences are restored only on an empty installation.")
            }},confirmButton={Button({vm.restoreBackup(candidate)},enabled=!vm.busy){Text("Restore data")}},
            dismissButton={TextButton({vm.dismissBackupCandidate()},enabled=!vm.busy){Text("Cancel")}})
    }else if(vm.backupIntro!="done"){
        val mode=vm.backupIntro
        val waiting=mode=="checking"||mode=="restoring"
        val canEnable=vm.defaultBackupSupported||vm.backupStatus.hasFolder
        AlertDialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
            title={Text(when(mode){"checking"->"Checking for existing workout data";"restoring"->"Found existing backup";"restored"->"Your workout data is restored";"existing"->"Existing data retained";else->"No backup detected"})},
            text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                if(waiting){LinearProgressIndicator(Modifier.fillMaxWidth());Text(if(mode=="checking")"Looking for accessible LiftLog backup files…" else vm.backupNotice)}
                else{
                    Text(vm.backupNotice)
                    if(mode=="empty"){
                        Text("If you have a backup file, manually select it. Android may require permission to access a previous installation’s backup.")
                        OutlinedButton(onBrowse,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Browse for backup file")}
                        OutlinedButton(onFindFolder,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Find backup in folder")}
                    }
                    Text("Automatic backup location: "+vm.backupStatus.destination,style=MaterialTheme.typography.bodySmall)
                    Text("Automatic backups are readable local JSON, retained outside the app, with up to three recent automatic copies. No AI or server credentials are included.",style=MaterialTheme.typography.bodySmall)
                    if(!canEnable)OutlinedButton(onSetupFolder,Modifier.fillMaxWidth(),enabled=!vm.busy){Text("Choose backup folder")}
                }
            }},confirmButton={
                if(!waiting)Button({vm.completeBackupIntro(true)},enabled=!vm.busy&&canEnable){Text("Continue & enable backup")}
            },dismissButton={
                if(!waiting)TextButton({vm.completeBackupIntro(false)},enabled=!vm.busy){Text("Continue without backup")}
            })
    }
    vm.backupSaved?.let{file->AlertDialog(onDismissRequest={vm.dismissBackupSaved()},title={Text("Backup saved successfully")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(file.name,fontWeight=FontWeight.Bold)
            Text("Saved at");Text(file.location,style=MaterialTheme.typography.bodyMedium)
            Text("Keep this file outside the app. On another installation use Settings → Browse & restore backup file.",style=MaterialTheme.typography.bodySmall)
        }},confirmButton={Button({vm.dismissBackupSaved()}){Text("Done")}})}
}
