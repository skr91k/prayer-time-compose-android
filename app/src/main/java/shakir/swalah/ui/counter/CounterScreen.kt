package shakir.swalah.ui.counter

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import shakir.swalah.R
import shakir.swalah.counter.CounterRepo
import shakir.swalah.counter.CounterTask
import shakir.swalah.counter.CounterView
import shakir.swalah.counter.CounterViewModel
import shakir.swalah.counter.DayProgress
import shakir.swalah.ui.common.AppScaffold
import shakir.swalah.ui.common.CenteredMessage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Colours of the web Counter (utils/src/pages/Counter.css). */
private object C {
    val Accent = Color(0xFF646CFF)
    val Card = Color(0xFF1E1E2E)
    val CardHigh = Color(0xFF2A2A3E)
    val Red = Color(0xFFFF4757)
    val Green = Color(0xFF4CAF50)
    val SaveGreen = Color(0xFF4ADE80)
    val Gray = Color(0xFF333333)
    val Input = Color(0xFF121212)
    val Muted = Color(0xFF888888)
    val Body = Color(0xFFCCCCCC)
}

/** Counter tab: tasks -> calendar -> counter, on the same Firestore data as utilitykit.web.app/counter. */
@Composable
fun CounterScreen(onBack: () -> Unit, vm: CounterViewModel = viewModel()) {
    BackHandler(enabled = vm.stack.size > 1) { vm.back() }
    val back = { if (!vm.back()) onBack() }
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = C.Accent, onPrimary = Color.White)) {
        when {
            !CounterRepo.configured -> AppScaffold("Counter | عداد", onBack) { p ->
                CenteredMessage("Counter isn't set up in this build (Firebase keys missing).", Modifier.padding(p))
            }
            vm.authLoading -> AppScaffold("Counter | عداد", onBack) { p -> Loading(Modifier.padding(p)) }
            vm.user == null -> LoginPrompt(vm, onBack)
            else -> when (val v = vm.view) {
                CounterView.Tasks -> TaskListPage(vm, onBack)
                is CounterView.Calendar -> CalendarPage(vm, v, back)
                is CounterView.All -> CalendarPage(vm, v, back)
                is CounterView.Counter -> CounterPage(vm, v, back)
            }
        }
    }
}

@Composable
private fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = C.Accent) }
}

// ---------------- Shared pieces ----------------

/** The web's modal: dark card, coloured title, grey + coloured buttons side by side. */
@Composable
private fun WebDialog(
    title: String,
    onDismiss: () -> Unit,
    titleColor: Color = Color.White,
    centered: Boolean = false,
    titleSize: Int = 22,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(16.dp)).padding(24.dp),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(title, color = titleColor, fontSize = titleSize.sp, fontWeight = FontWeight.Medium, textAlign = if (centered) TextAlign.Center else TextAlign.Start)
            Spacer(Modifier.height(16.dp))
            content()
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = buttons)
        }
    }
}

@Composable
private fun RowScope.WebButton(text: String, bg: Color, fg: Color = Color.White, enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg, disabledContainerColor = bg.copy(alpha = 0.4f), disabledContentColor = fg.copy(alpha = 0.6f)),
        modifier = Modifier.weight(1f).heightIn(min = if (small) 40.dp else 48.dp),
    ) { Text(text, fontSize = if (small) 14.sp else 16.sp) }
}

/** Indigo outlined circle button (web .task-switch-btn). */
@Composable
private fun CircleArrow(left: Boolean, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(40.dp).clip(CircleShape).border(1.dp, C.Accent, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            desc, tint = C.Accent, modifier = Modifier.size(20.dp),
        )
    }
}

// ---------------- Sign in ----------------

@Composable
private fun LoginPrompt(vm: CounterViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    AppScaffold("Counter | عداد", onBack) { p ->
        Box(Modifier.padding(p).fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, RoundedCornerShape(20.dp), ambientColor = C.Accent, spotColor = C.Accent)
                    .background(Brush.linearGradient(listOf(C.Card, C.CardHigh)), RoundedCornerShape(20.dp))
                    .border(1.dp, Color(0xFF34344A), RoundedCornerShape(20.dp))
                    .padding(start = 28.dp, end = 28.dp, top = 36.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .shadow(16.dp, CircleShape, ambientColor = C.Accent, spotColor = C.Accent)
                        .background(C.Card, CircleShape)
                        .border(3.dp, C.Accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("+1", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(18.dp))
                Text("Sign in to count", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Your counts are saved to your account", color = Color(0xFF8A8AA0), fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { vm.signInGoogle(context) },
                    enabled = !vm.signInBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF222222)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { vm.signInGuest() },
                    enabled = !vm.signInBusy,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF44445E)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFC8C8E0)),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Continue as Guest", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                if (vm.signInBusy) {
                    Spacer(Modifier.height(16.dp))
                    CircularProgressIndicator(color = C.Accent)
                }
                vm.signInError?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = C.Red, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// ---------------- Task list ----------------

@Composable
private fun TaskListPage(vm: CounterViewModel, onBack: () -> Unit) {
    var form by remember { mutableStateOf<TaskFormTarget?>(null) }
    var deleting by remember { mutableStateOf<CounterTask?>(null) }
    var draft by remember { mutableStateOf<List<String>?>(null) } // reorder mode: working order
    var menu by remember { mutableStateOf(false) }
    val userTasks = vm.calendarTasks
    val reordering = draft != null

    AppScaffold(
        title = "Counter | عداد",
        onBack = onBack,
        smallTitle = true,
        actions = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Account") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val u = vm.user
                    DropdownMenuItem(
                        text = { Text(if (u?.isAnonymous == true) "Guest" else u?.email ?: "Signed in") },
                        onClick = {},
                        enabled = false,
                    )
                    DropdownMenuItem(text = { Text("Sign out") }, onClick = { menu = false; vm.signOut() })
                }
            }
        },
    ) { p ->
        if (vm.tasksLoading) return@AppScaffold Loading(Modifier.padding(p))
        val byId = vm.tasks.associateBy { it.id }
        val visible = draft?.let { ids -> vm.tasks.filter { it.isDefault } + ids.mapNotNull { byId[it] } } ?: vm.tasks
        LazyColumn(Modifier.padding(p).fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
            item {
                // Web header: "Tasks", [Reorder] [+ Add Task] (or [Done] while reordering).
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tasks", color = Color.White, fontSize = 20.sp, modifier = Modifier.weight(1f))
                    if (reordering) {
                        HeaderButton("Done", filled = true) {
                            draft?.let { if (it != userTasks.map { t -> t.id }) vm.reorder(it) }
                            draft = null
                        }
                    } else {
                        if (userTasks.size > 1) {
                            HeaderButton("Reorder", filled = false) { draft = userTasks.map { it.id } }
                            Spacer(Modifier.width(8.dp))
                        }
                        HeaderButton("+ Add Task", filled = true) { form = TaskFormTarget(null) }
                    }
                }
            }
            items(visible, key = { it.id }) { t ->
                TaskRow(
                    t,
                    reordering = reordering,
                    onClick = {
                        if (reordering) return@TaskRow
                        if (vm.shouldEditFirst(t)) form = TaskFormTarget(t, openAfter = true) else vm.openTask(t)
                    },
                    onEdit = { form = TaskFormTarget(t) },
                    onDelete = { deleting = t },
                    onMove = { step ->
                        draft = draft?.let { ids ->
                            val from = ids.indexOf(t.id)
                            val to = from + step
                            if (from == -1 || to !in ids.indices) ids
                            else ids.toMutableList().apply { this[from] = this[to]; this[to] = t.id }
                        }
                    },
                )
            }
        }
    }

    form?.let { f ->
        TaskFormDialog(f.task, onDismiss = { form = null }) { name, target, atOnce ->
            if (f.task == null) vm.addTask(name, target, atOnce) else vm.editTask(f.task.id, name, target, atOnce)
            form = null
            if (f.openAfter && f.task != null) vm.openTask(f.task)
        }
    }
    deleting?.let { t ->
        WebDialog(
            "Delete Task?",
            onDismiss = { deleting = null },
            buttons = {
                WebButton("Cancel", C.Gray) { deleting = null }
                WebButton("Delete", C.Red) { vm.deleteTask(t.id); deleting = null }
            },
        ) { Text("Are you sure you want to delete \"${t.name}\"?", color = C.Body) }
    }
}

/** [openAfter]: first tap on a default task - open it once the edit is saved. */
private class TaskFormTarget(val task: CounterTask?, val openAfter: Boolean = false)

@Composable
private fun HeaderButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .clip(shape)
            .then(if (filled) Modifier.background(C.Accent) else Modifier.border(1.dp, C.Accent, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(text, color = if (filled) Color.White else C.Accent, fontSize = 13.sp) }
}

@Composable
private fun TaskRow(
    t: CounterTask,
    reordering: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(C.Card)
            .clickable(enabled = !reordering, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                (if (t.targetCount == null) "Indefinite" else "Target: ${t.targetCount}") +
                    if (t.countAtOnce > 1) " | +${t.countAtOnce}/tap" else "",
                color = C.Muted,
                fontSize = 12.sp,
            )
        }
        if (!t.isDefault) {
            if (reordering) {
                IconButton(onClick = { onMove(-1) }) { Icon(Icons.Default.KeyboardArrowUp, "Move up", tint = C.Muted) }
                IconButton(onClick = { onMove(1) }) { Icon(Icons.Default.KeyboardArrowDown, "Move down", tint = C.Muted) }
            } else {
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Edit", tint = C.Muted, modifier = Modifier.size(18.dp)) }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete", tint = C.Muted, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

@Composable
private fun TaskFormDialog(task: CounterTask?, onDismiss: () -> Unit, onSave: (String, Int?, Int) -> Unit) {
    var name by remember { mutableStateOf(task?.name ?: "") }
    var target by remember { mutableStateOf(task?.targetCount?.toString() ?: "10") }
    var atOnce by remember { mutableStateOf(task?.countAtOnce?.toString() ?: "1") }
    var indefinite by remember { mutableStateOf(task != null && task.targetCount == null) }
    WebDialog(
        if (task == null) "New Task" else "Edit Task",
        onDismiss = onDismiss,
        buttons = {
            WebButton("Cancel", C.Gray, onClick = onDismiss)
            WebButton(if (task == null) "Create" else "Update", C.SaveGreen, fg = Color.Black, enabled = name.isNotBlank()) {
                onSave(
                    name.trim(),
                    if (indefinite) null else target.toIntOrNull()?.takeIf { it > 0 } ?: 10,
                    atOnce.toIntOrNull()?.takeIf { it > 0 } ?: 1,
                )
            }
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            FieldLabel("Task Name")
            WebField(name, { name = it }, placeholder = "e.g. سبحان الله")
            Row(
                Modifier.fillMaxWidth().clickable { indefinite = !indefinite }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(indefinite, { indefinite = it }, colors = CheckboxDefaults.colors(checkedColor = C.Accent, uncheckedColor = C.Muted))
                Text("Indefinite (no target)", color = C.Body)
            }
            if (!indefinite) {
                FieldLabel("Target Count")
                WebField(target, { target = it.filter(Char::isDigit) }, number = true)
                Spacer(Modifier.height(12.dp))
            }
            FieldLabel("Count at Once (increment per tap)")
            WebField(atOnce, { atOnce = it.filter(Char::isDigit) }, number = true)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = C.Body, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun WebField(value: String, onChange: (String) -> Unit, number: Boolean = false, placeholder: String? = null) {
    OutlinedTextField(
        value, onChange,
        singleLine = !(!number && value.length > 30),
        placeholder = placeholder?.let { { Text(it, color = C.Muted) } },
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = C.Input, unfocusedContainerColor = C.Input,
            focusedBorderColor = C.Accent, unfocusedBorderColor = C.Gray,
            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = C.Accent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

// ---------------- Calendar ----------------

/** 0..1 completion of a task on a day; indefinite tasks count as done once started. */
private fun score(t: CounterTask, p: DayProgress?): Float = when {
    p == null || p.count <= 0 -> 0f
    t.targetCount == null -> 1f
    else -> (p.count.toFloat() / t.targetCount).coerceAtMost(1f)
}

private fun scoreColor(s: Float): Color? = if (s <= 0f) null else C.Green.copy(alpha = 0.2f + s * 0.6f)

private val displayDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

@Composable
private fun CalendarPage(vm: CounterViewModel, v: CounterView, onBack: () -> Unit) {
    val all = v as? CounterView.All
    val single = (v as? CounterView.Calendar)?.let { vm.task(it.taskId) }
    val tasks = if (all != null) vm.calendarTasks else listOfNotNull(single)
    val title = (if (all != null) vm.lastCalendarTask(all)?.name else single?.name) ?: ""
    val canSwitch = vm.calendarTasks.size > 1
    var confirmDate by remember { mutableStateOf<LocalDate?>(null) }
    var pickDate by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val month = vm.month

    AppScaffold("Tasks", onBack = onBack) { p ->
        Column(Modifier.padding(p).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // Task header: prev / name / next, and the All toggle. In All mode they're dimmed; any of them toggles back.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val dim = Modifier.alpha(if (all != null) 0.4f else 1f)
                if (canSwitch) CircleArrow(true, "Previous task", dim) { if (all != null) vm.toggleAll() else vm.switchTask(-1) }
                // Same as the counter page title: titleMedium, up to 2 lines, start always shown.
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).then(dim)
                        .then(if (all != null) Modifier.clickable { vm.toggleAll() } else Modifier),
                )
                if (canSwitch) {
                    CircleArrow(false, "Next task", dim) { if (all != null) vm.toggleAll() else vm.switchTask(1) }
                    Spacer(Modifier.width(10.dp))
                    val shape = RoundedCornerShape(50)
                    Box(
                        Modifier.clip(shape)
                            .then(if (all != null) Modifier.background(C.Accent) else Modifier.border(1.dp, C.Accent, shape))
                            .clickable { vm.toggleAll() }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) { Text("All", color = if (all != null) Color.White else C.Accent, fontSize = 16.sp) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.changeMonth(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", tint = C.Accent) }
                Text(
                    "${month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${month.year}",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.changeMonth(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", tint = C.Accent) }
            }
            Spacer(Modifier.height(12.dp))

            // Sunday-first grid, like the web.
            Row(Modifier.fillMaxWidth()) {
                listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 13.sp, color = C.Muted)
                }
            }
            Spacer(Modifier.height(6.dp))
            val lead = month.atDay(1).dayOfWeek.value % 7
            val cells: List<Int?> = List(lead) { null } + (1..month.lengthOfMonth()).toList()
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    (0 until 7).forEach { i ->
                        val day = week.getOrNull(i)
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(6.dp)) {
                            if (day != null) {
                                val date = month.atDay(day)
                                val (color, label) = dayInfo(date.toString(), tasks, vm.progress, all != null)
                                DayCell(day, label, color, isToday = date == today) {
                                    when {
                                        all != null -> pickDate = date
                                        date == today -> single?.let { vm.openDate(it.id, date.toString()) }
                                        else -> confirmDate = date
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Legend(C.Green.copy(alpha = 0.3f), "Partial")
                Spacer(Modifier.width(24.dp))
                Legend(C.Green.copy(alpha = 0.8f), "Complete")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    confirmDate?.let { d ->
        WebDialog(
            "Not Today",
            onDismiss = { confirmDate = null },
            titleColor = C.Green,
            centered = true,
            buttons = {
                WebButton("Cancel", C.Gray) { confirmDate = null }
                WebButton("Continue", C.Green) { confirmDate = null; single?.let { vm.openDate(it.id, d.toString()) } }
            },
        ) { Text("Do task for ${d.format(displayDate)}?", color = C.Body, textAlign = TextAlign.Center) }
    }
    pickDate?.let { d ->
        val key = d.toString()
        // Not-done first, keeping the user's order within each group.
        val rows = tasks.map { t ->
            val pr = vm.progress[t.id]?.get(key)
            Triple(t, pr?.count ?: 0, score(t, pr) >= 1f)
        }.sortedBy { it.third }
        WebDialog(
            d.format(displayDate),
            onDismiss = { pickDate = null },
            titleColor = C.Green,
            centered = true,
            buttons = { WebButton("Cancel", C.Gray) { pickDate = null } },
        ) {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Text(
                    if (d == today) "Which task to do?" else "Not today. Which task to do?",
                    color = C.Body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                rows.forEach { (t, c, done) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(C.CardHigh)
                            .clickable { pickDate = null; vm.openDate(t.id, key) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(t.name, color = Color.White, modifier = Modifier.weight(1f).alpha(if (done) 0.55f else 1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (done) "✓ " else "") + if (t.targetCount == null) "$c" else "$c / ${t.targetCount}",
                            color = if (done) C.Green else C.Muted,
                        )
                    }
                }
            }
        }
    }
}

/** Cell colour (null = plain cell) and small label: the count (one task) or done/total (All). */
private fun dayInfo(date: String, tasks: List<CounterTask>, progress: Map<String, Map<String, DayProgress>>, all: Boolean): Pair<Color?, String?> {
    if (!all) {
        val t = tasks.firstOrNull() ?: return null to null
        val p = progress[t.id]?.get(date)
        return scoreColor(score(t, p)) to p?.count?.toString()
    }
    if (tasks.isEmpty()) return null to null
    var total = 0f
    var done = 0
    var started = false
    tasks.forEach { t ->
        val p = progress[t.id]?.get(date)
        val s = score(t, p)
        total += s
        if (s >= 1f) done++
        if (p != null && p.count > 0) started = true
    }
    return scoreColor(total / tasks.size) to (if (started) "$done/${tasks.size}" else null)
}

@Composable
private fun DayCell(day: Int, label: String?, color: Color?, isToday: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(color ?: Color.Transparent)
            .then(if (isToday) Modifier.border(BorderStroke(2.dp, C.Accent), shape) else Modifier)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("$day", color = Color.White, fontSize = 14.sp, lineHeight = 16.sp)
        if (label != null) Text(label, fontSize = 8.sp, lineHeight = 10.sp, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(color, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text, color = C.Muted, fontSize = 14.sp)
    }
}

// ---------------- Counter ----------------

@Composable
private fun CounterPage(vm: CounterViewModel, v: CounterView.Counter, onBack: () -> Unit) {
    val task = vm.task(v.taskId) ?: return Loading()
    var settings by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var resetConfirm by remember { mutableStateOf(false) }
    val count = vm.count
    val text = when {
        count == null -> "..."
        task.targetCount != null -> "$count / ${task.targetCount}"
        else -> "$count"
    }
    val title = if (v.date != null && v.date != CounterViewModel.today()) "${task.name} · ${LocalDate.parse(v.date).format(displayDate)}" else task.name

    AppScaffold(
        title = title,
        onBack = onBack,
        smallTitle = true,
        actions = {
            IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings", tint = C.Accent) }
            Box(
                Modifier
                    .padding(end = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(C.Red)
                    .clickable { if (task.isDefault) vm.reset() else resetConfirm = true }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) { Text("Reset", color = Color.White, fontSize = 16.sp) }
        },
    ) { p ->
        BoxWithConstraints(Modifier.padding(p).fillMaxSize(), contentAlignment = Alignment.Center) {
            val size = minOf(maxWidth, maxHeight) * 0.82f
            Box(
                Modifier
                    .size(size)
                    .alpha(if (vm.cooldown) 0.6f else 1f)
                    .shadow(32.dp, CircleShape, ambientColor = C.Accent, spotColor = C.Accent)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(C.Card, C.CardHigh)))
                    .border(BorderStroke(4.dp, C.Accent), CircleShape)
                    .clickable { vm.increment() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text,
                    color = Color.White,
                    fontSize = when {
                        text.length >= 9 -> 40.sp
                        text.length >= 5 -> 56.sp
                        else -> 88.sp
                    },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    "+${task.countAtOnce}",
                    color = Color(0xFF22C55E),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = size * 0.16f, end = size * 0.16f),
                )
            }
        }
    }

    if (settings) {
        WebDialog(
            "Settings",
            onDismiss = { settings = false },
            titleSize = 18,
            buttons = { WebButton("Close", C.Gray, small = true) { settings = false } },
        ) {
            Column {
                Text(
                    "Tap delay (0-2s) to prevent double taps: ${"%.1f".format(Locale.ENGLISH, vm.delayMs / 1000f)}s",
                    color = C.Body,
                    fontSize = 13.sp,
                )
                Slider(
                    value = vm.delayMs.toFloat(),
                    onValueChange = { vm.setDelay((it / 100).toInt() * 100) },
                    valueRange = 0f..2000f,
                    steps = 19,
                    colors = SliderDefaults.colors(thumbColor = C.Accent, activeTrackColor = C.Accent, inactiveTrackColor = Color(0xFFEEEEEE)),
                )
                Spacer(Modifier.height(8.dp))
                Text("Vibration on each tap", color = C.Body, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CounterViewModel.VIBRATION_LEVELS.forEachIndexed { i, label ->
                        val on = vm.vibration == i
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(shape)
                                .then(if (on) Modifier.background(C.Accent) else Modifier.border(1.dp, C.Accent.copy(alpha = 0.5f), shape))
                                .clickable { vm.chooseVibration(i) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(label, color = if (on) Color.White else C.Body, fontSize = 12.sp, maxLines = 1) }
                    }
                }
                if (!task.isDefault) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { settings = false; editing = true },
                        border = BorderStroke(1.dp, C.Accent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Edit Task", color = C.Accent, fontSize = 14.sp) }
                }
            }
        }
    }
    if (editing) {
        TaskFormDialog(task, onDismiss = { editing = false }) { name, target, atOnce ->
            vm.editTask(task.id, name, target, atOnce)
            editing = false
        }
    }
    if (vm.showFinish) {
        WebDialog(
            "Target Reached!",
            onDismiss = { vm.showFinish = false },
            titleColor = C.Green,
            centered = true,
            buttons = {
                WebButton("Continue", C.Gray) { vm.showFinish = false }
                WebButton("Finish", C.Green) { vm.finish() }
            },
        ) { Text("You've completed $count / ${task.targetCount}", color = C.Body, textAlign = TextAlign.Center) }
    }
    if (resetConfirm) {
        WebDialog(
            "Reset Count?",
            onDismiss = { resetConfirm = false },
            buttons = {
                WebButton("Cancel", C.Gray) { resetConfirm = false }
                WebButton("Reset", C.Red) { resetConfirm = false; vm.reset() }
            },
        ) {
            Text(
                "This will reset ${if (v.date == CounterViewModel.today()) "today's" else "this day's"} count to 0",
                color = C.Body,
            )
        }
    }
}
