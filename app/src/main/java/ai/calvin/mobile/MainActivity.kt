package ai.calvin.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF07111F)
private val Panel = Color(0xFF101F32)
private val Cyan = Color(0xFF35D5F2)
private val Muted = Color(0xFF9CB0C5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CalvinApp() }
    }
}

@Composable
fun CalvinApp() {
    var page by remember { mutableStateOf("Home") }
    var query by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var response by remember { mutableStateOf("Your workspace is ready. Connect an AI provider in Model Centre to enable cloud reasoning.") }
    var tasks by remember { mutableStateOf(listOf("Explore CALVIN capabilities")) }
    val modules = listOf("Home","AI Chat","AI Council","Prediction Lab","Mathematics Lab","Research Centre","Autonomous Agent","Vision Centre","Voice Centre","Night Watch","Developer Studio","App Builder","Website Builder","Deployment Centre","Business Intelligence","Documents","Knowledge Library","Model Centre","Security Centre","Task Manager","Project Manager","Diagnostics","Settings")
    MaterialTheme(colorScheme = darkColorScheme(primary=Cyan, background=Navy, surface=Panel)) {
        Row(Modifier.fillMaxSize().background(Navy)) {
            Column(Modifier.width(76.dp).fillMaxHeight().padding(vertical=18.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                Text("C", color=Cyan, fontSize=30.sp, fontWeight=FontWeight.Black)
                Spacer(Modifier.height(24.dp))
                listOf("Home","AI Chat","Prediction Lab","Task Manager","Settings").forEach { item ->
                    IconButton(onClick={page=item}) {
                        Icon(when(item){"Home"->Icons.Default.Home;"AI Chat"->Icons.Default.Chat;"Prediction Lab"->Icons.Default.ShowChart;"Task Manager"->Icons.Default.CheckCircle;else->Icons.Default.Settings}, item, tint=if(page==item) Cyan else Muted)
                    }
                }
            }
            Column(Modifier.fillMaxSize().padding(end=16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top=22.dp,bottom=12.dp), verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("CALVIN THE AI", color=Color.White, fontWeight=FontWeight.Bold, fontSize=20.sp)
                        Text("PERSONAL INTELLIGENCE PLATFORM", color=Cyan, fontSize=9.sp, letterSpacing=1.5.sp)
                    }
                    Text("GEN 3", color=Cyan, fontSize=11.sp)
                }
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search modules and tools…",color=Muted)},leadingIcon={Icon(Icons.Default.Search,null)})
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    item {
                        when(page) {
                            "AI Chat" -> ChatPanel(prompt,{prompt=it},response,{response=it})
                            "Task Manager" -> TaskPanel(tasks,{tasks=it})
                            "Prediction Lab" -> InfoPanel("Prediction Laboratory","Import a dataset, inspect quality, establish a baseline, train candidate models and evaluate on unseen data.","CSV / Excel / JSON • validation • backtesting • calibration")
                            "Mathematics Lab" -> InfoPanel("Mathematics Laboratory","Numerical and symbolic workbench. Enter an expression in AI Chat or connect a computation service.","Algebra • calculus • statistics • matrices • optimisation")
                            "Security Centre" -> InfoPanel("Security Centre","Local app shell uses Android platform security. No account backend or remote security monitoring is configured yet.","No secrets embedded • HTTPS-only policy • device-level controls")
                            "Model Centre" -> InfoPanel("Model Centre","Provider adapters are planned. Add credentials only through a secure backend integration; never paste private keys into shared projects.","Provider registry • model capabilities • routing")
                            "Settings" -> InfoPanel("Settings","CALVIN preferences and privacy controls.","Theme • privacy • account • permissions")
                            else -> HomePanel(page)
                        }
                    }
                    items(modules.filter { it.contains(query,true) && it!=page }) { module ->
                        Card(Modifier.fillMaxWidth().clickable { page=module }, colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(14.dp)) {
                            Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(module,color=Color.White,modifier=Modifier.weight(1f),fontWeight=FontWeight.Medium)
                                Icon(Icons.Default.ChevronRight,null,tint=Cyan)
                            }
                        }
                    }
                }
                Text("CALVIN • Local interface build 1.0.0",color=Muted,fontSize=10.sp,modifier=Modifier.padding(vertical=10.dp))
            }
        }
    }
}

@Composable fun HomePanel(page:String) {
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Card(colors=CardDefaults.cardColors(containerColor=Panel)) {
            Column(Modifier.padding(20.dp)) {
                Text("Good to see you.",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
                Text("Your AI operating environment.",color=Muted)
                Spacer(Modifier.height(14.dp))
                Text("OBSERVE  →  REASON  →  PLAN  →  VERIFY",color=Cyan,fontSize=11.sp)
            }
        }
        Text("CAPABILITY CENTRE",color=Muted,fontSize=11.sp,fontWeight=FontWeight.Bold)
        Text("Choose a module below or use the navigation rail. Cloud AI, agent execution and deployment require configured services.",color=Muted)
    }
}
@Composable fun InfoPanel(title:String,body:String,detail:String) {
    Card(colors=CardDefaults.cardColors(containerColor=Panel)) { Column(Modifier.padding(20.dp)) {
        Text(title,color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)
        Spacer(Modifier.height(10.dp)); Text(body,color=Muted)
        Spacer(Modifier.height(14.dp)); Text(detail,color=Cyan,fontSize=12.sp)
    } }
}
@Composable fun ChatPanel(prompt:String,onPrompt:(String)->Unit,response:String,onResponse:(String)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        InfoPanel("AI Chat","This initial build provides the interaction surface. A live assistant requires a configured provider and secure backend.","No model is falsely represented as connected.")
        OutlinedTextField(prompt,onPrompt,Modifier.fillMaxWidth(),label={Text("Your instruction")},minLines=3)
        Button(onClick={onResponse(if(prompt.isBlank()) "Enter an instruction first." else "Request saved locally in this session. Connect a provider backend to execute: $prompt")},modifier=Modifier.fillMaxWidth()) { Text("Submit instruction") }
        Text(response,color=Muted)
    }
}
@Composable fun TaskPanel(tasks:List<String>,onTasks:(List<String>)->Unit) {
    var task by remember { mutableStateOf("") }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("TASK MANAGER",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold)
        OutlinedTextField(task,{task=it},Modifier.fillMaxWidth(),label={Text("New task")})
        Button(onClick={if(task.isNotBlank()){onTasks(tasks+task.trim());task=""}},modifier=Modifier.fillMaxWidth()) { Text("Add task") }
        tasks.forEachIndexed { index,value ->
            Card(colors=CardDefaults.cardColors(containerColor=Panel)) {
                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(value,color=Color.White,modifier=Modifier.weight(1f))
                    IconButton(onClick={onTasks(tasks.filterIndexed{ i,_->i!=index })}) { Icon(Icons.Default.Delete,null,tint=Muted) }
                }
            }
        }
    }
}
