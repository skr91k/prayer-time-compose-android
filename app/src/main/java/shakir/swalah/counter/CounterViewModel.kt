package shakir.swalah.counter

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** One page of the Counter tab. Back walks the stack: counter -> calendar -> tasks. */
sealed interface CounterView {
    data object Tasks : CounterView
    data class Calendar(val taskId: String) : CounterView
    /** Every calendar task in one grid; [lastId] is the task shown dimmed and returned to on toggle. */
    data class All(val lastId: String?) : CounterView
    /** [date] is null for Quick Count, which has no calendar. */
    data class Counter(val taskId: String, val date: String?) : CounterView
}

/** Port of the web Counter page (utils/src/pages/Counter.tsx) on the same Firestore data. */
class CounterViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = app.getSharedPreferences("counter", Context.MODE_PRIVATE)

    var authLoading by mutableStateOf(CounterRepo.configured)
        private set
    var user by mutableStateOf<FirebaseUser?>(null)
        private set
    var signInBusy by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<String?>(null)

    var tasks by mutableStateOf<List<CounterTask>>(emptyList())
        private set
    var tasksLoading by mutableStateOf(true)
        private set

    var stack by mutableStateOf<List<CounterView>>(listOf(CounterView.Tasks))
        private set
    val view: CounterView get() = stack.last()

    var month by mutableStateOf(YearMonth.now())
        private set
    /** taskId -> date -> progress, for [month] of the calendar on screen. */
    var progress by mutableStateOf<Map<String, Map<String, DayProgress>>>(emptyMap())
        private set

    var count by mutableStateOf<Int?>(null)
        private set
    var cooldown by mutableStateOf(false)
        private set
    var showFinish by mutableStateOf(false)
    private var finishShown = false
    var delayMs by mutableStateOf(prefs.getInt(KEY_DELAY, 500))
        private set
    /** Tap vibration: index into [VIBRATION_LEVELS] (0 = off). */
    var vibration by mutableStateOf(prefs.getInt(KEY_VIBRATION, 2))
        private set

    private var tasksReg: ListenerRegistration? = null
    private var progressRegs: List<ListenerRegistration> = emptyList()
    private var progressKey: String? = null
    private var countReg: ListenerRegistration? = null
    private var cooldownJob: Job? = null
    private var autoOpenedAll = false

    private val authListener = FirebaseAuth.AuthStateListener { a ->
        val u = a.currentUser
        authLoading = false
        if (u?.uid == user?.uid) return@AuthStateListener
        user = u
        onUserChanged(u)
    }

    init {
        if (CounterRepo.configured) CounterRepo.auth(ctx).addAuthStateListener(authListener)
    }

    private fun onUserChanged(u: FirebaseUser?) {
        tasksReg?.remove()
        clearProgress()
        countReg?.remove()
        tasks = emptyList()
        tasksLoading = true
        stack = listOf(CounterView.Tasks)
        autoOpenedAll = false
        if (u == null) return
        tasksReg = CounterRepo.listenTasks(ctx, u.uid) { list ->
            tasks = list
            tasksLoading = false
            afterTasksChanged()
        }
    }

    val calendarTasks: List<CounterTask> get() = tasks.filter { !it.isDefault }
    fun task(id: String): CounterTask? = tasks.firstOrNull { it.id == id }

    /** In All mode: the task named (dimmed) in the header and returned to on toggle. */
    fun lastCalendarTask(all: CounterView.All): CounterTask? =
        calendarTasks.firstOrNull { it.id == all.lastId } ?: calendarTasks.firstOrNull()

    private fun afterTasksChanged() {
        // A task on screen was deleted (here or on the web) -> back to the list.
        val gone = stack.any { v ->
            (v is CounterView.Calendar && task(v.taskId) == null) || (v is CounterView.Counter && task(v.taskId) == null)
        }
        if (gone) go(listOf(CounterView.Tasks))
        // "All" remembered from last time: open it on top of the list, once.
        if (!autoOpenedAll) {
            autoOpenedAll = true
            val remembered = prefs.getString(KEY_ALL, null)
            if (remembered != null && stack == listOf(CounterView.Tasks) && calendarTasks.size >= 2) {
                go(listOf(CounterView.Tasks, CounterView.All(remembered.ifEmpty { null })))
            }
        }
        syncProgress()
    }

    // ---- Navigation ----

    private fun go(s: List<CounterView>) {
        val old = stack.last()
        stack = s
        // Fresh from the list: start at this month (back from counting keeps the month).
        if (old is CounterView.Tasks && (s.last() is CounterView.Calendar || s.last() is CounterView.All)) month = YearMonth.now()
        if (s.last() != old && s.last() is CounterView.Counter) startCounter(s.last() as CounterView.Counter)
        syncProgress()
    }

    private fun push(v: CounterView) = go(stack + v)
    private fun replaceTop(v: CounterView) = go(stack.dropLast(1) + v)

    /** False when already on the task list (the screen then closes). */
    fun back(): Boolean {
        if (stack.size <= 1) return false
        go(stack.dropLast(1))
        return true
    }

    fun openTask(t: CounterTask) = push(if (t.isDefault) CounterView.Counter(t.id, null) else CounterView.Calendar(t.id))

    fun openDate(taskId: String, date: String) = push(CounterView.Counter(taskId, date))

    fun switchTask(step: Int) {
        val v = view as? CounterView.Calendar ?: return
        val list = calendarTasks
        val i = list.indexOfFirst { it.id == v.taskId }
        if (i == -1 || list.size < 2) return
        replaceTop(CounterView.Calendar(list[(i + step + list.size) % list.size].id))
    }

    fun toggleAll() {
        when (val v = view) {
            is CounterView.All -> {
                prefs.edit { remove(KEY_ALL) }
                lastCalendarTask(v)?.let { replaceTop(CounterView.Calendar(it.id)) }
            }
            is CounterView.Calendar -> {
                prefs.edit { putString(KEY_ALL, v.taskId) }
                replaceTop(CounterView.All(v.taskId))
            }
            else -> {}
        }
    }

    fun changeMonth(step: Int) {
        month = month.plusMonths(step.toLong())
        syncProgress()
    }

    // ---- Progress listeners for the calendar on screen ----

    private fun syncProgress() {
        val u = user ?: return clearProgress()
        val ids = when (val v = view) {
            is CounterView.Calendar -> listOf(v.taskId)
            is CounterView.All -> calendarTasks.map { it.id }
            else -> return // keep listening while counting so the calendar is current on return
        }
        val key = "$month|${ids.joinToString(",")}"
        if (key == progressKey) return
        clearProgress()
        progressKey = key
        val monthStr = month.toString()
        progressRegs = ids.map { id ->
            CounterRepo.listenMonth(ctx, u.uid, id, monthStr) { data ->
                if (progressKey == key) progress = progress + (id to data)
            }
        }
    }

    private fun clearProgress() {
        progressRegs.forEach { it.remove() }
        progressRegs = emptyList()
        progressKey = null
        progress = emptyMap()
    }

    // ---- Counting ----

    private fun startCounter(v: CounterView.Counter) {
        val u = user ?: return
        countReg?.remove()
        count = null
        finishShown = false
        showFinish = false
        cooldown = false
        cooldownJob?.cancel()
        countReg = CounterRepo.readCount(ctx, u.uid, v.taskId, v.date) { c ->
            if (view == v) count = c
        }
    }

    /** Null = tap ignored (loading / cooldown); true = this tap reached the target. */
    fun increment(): Boolean? {
        val v = view as? CounterView.Counter ?: return null
        val t = task(v.taskId) ?: return null
        val u = user ?: return null
        val c = count ?: return null
        if (cooldown || showFinish) return null
        if (delayMs > 0) {
            cooldown = true
            cooldownJob?.cancel()
            cooldownJob = viewModelScope.launch { delay(delayMs.toLong()); cooldown = false }
        }
        var n = c + t.countAtOnce
        // Stop exactly on the target the first time it's reached.
        val target = t.targetCount
        if (target != null && !finishShown && c < target && n > target) n = target
        count = n
        val reached = !t.isDefault && target != null && n >= target && !finishShown
        vibrate(reached)
        CounterRepo.saveCount(ctx, u.uid, t, v.date, n)
        if (!t.isDefault && target != null && n >= target && !finishShown) {
            beep()
            showFinish = true
            finishShown = true
            return true
        }
        return false
    }

    fun reset() {
        val v = view as? CounterView.Counter ?: return
        val t = task(v.taskId) ?: return
        val u = user ?: return
        count = 0
        cooldown = false
        cooldownJob?.cancel()
        finishShown = false
        CounterRepo.saveCount(ctx, u.uid, t, v.date, 0)
    }

    fun finish() {
        showFinish = false
        beep()
        back()
    }

    /**
     * A default adhkar task tapped for the first time ever (on this phone) opens its editor instead,
     * so the user can set target / count-at-once first.
     */
    fun shouldEditFirst(t: CounterTask): Boolean {
        if (t.isDefault || t.name !in CounterRepo.DEFAULT_ADHKAR) return false
        val seen = prefs.getStringSet(KEY_FIRST_EDIT, emptySet())!!
        if (t.id in seen) return false
        prefs.edit { putStringSet(KEY_FIRST_EDIT, seen + t.id) }
        return true
    }

    fun chooseVibration(level: Int) {
        vibration = level
        prefs.edit { putInt(KEY_VIBRATION, level) }
        vibrate() // a sample of the chosen strength
    }

    fun setDelay(ms: Int) {
        delayMs = ms
        prefs.edit { putInt(KEY_DELAY, ms) }
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
    }

    /**
     * Buzz on every counted tap. Sent as ALARM vibration: on Samsung, TOUCH / MEDIA vibrations (incl.
     * the prebaked "heavy click") run but are scaled down to "medium-low" and short ones aren't felt.
     */
    private fun vibrate(long: Boolean = false) {
        if (vibration == 0) return
        // Light / Medium / Strong: longer and harder (amplitude only where the motor supports it).
        val (ms, amp) = when (vibration) { 1 -> 40L to 100; 2 -> 70L to 180; else -> 110L to 255 }
        runCatching {
            val v = vibrator ?: return
            val effect = VibrationEffect.createOneShot(if (long) 500 else ms, if (v.hasAmplitudeControl()) amp else VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
            }
        }
    }

    private fun beep() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 60)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 400)
        }
    }

    // ---- Task edits (Firestore listeners update the list, also offline) ----

    fun addTask(name: String, target: Int?, atOnce: Int) {
        val u = user ?: return
        CounterRepo.createTask(ctx, u.uid, name, target, atOnce)
    }

    fun editTask(id: String, name: String, target: Int?, atOnce: Int) {
        val u = user ?: return
        CounterRepo.updateTask(ctx, u.uid, id, name, target, atOnce)
    }

    fun deleteTask(id: String) {
        val u = user ?: return
        CounterRepo.deleteTask(ctx, u.uid, id)
    }

    fun reorder(orderedIds: List<String>) {
        val u = user ?: return
        // Show the new order at once; the listener confirms it.
        val byId = tasks.associateBy { it.id }
        tasks = tasks.filter { it.isDefault } + orderedIds.mapIndexedNotNull { i, id -> byId[id]?.copy(order = i.toLong()) }
        CounterRepo.reorder(ctx, u.uid, orderedIds)
    }

    // ---- Auth ----

    fun signInGoogle(activityContext: Context) {
        signInBusy = true
        signInError = null
        viewModelScope.launch {
            CounterAuth.signInWithGoogle(activityContext) { err ->
                signInBusy = false
                signInError = err
            }
        }
    }

    fun signInGuest() {
        signInBusy = true
        signInError = null
        CounterAuth.signInAsGuest(ctx) { err ->
            signInBusy = false
            signInError = err
        }
    }

    fun signOut() {
        viewModelScope.launch { CounterAuth.signOut(ctx) }
    }

    override fun onCleared() {
        if (CounterRepo.configured) CounterRepo.auth(ctx).removeAuthStateListener(authListener)
        tasksReg?.remove()
        clearProgress()
        countReg?.remove()
    }

    companion object {
        private const val KEY_DELAY = "counter_delay"
        private const val KEY_VIBRATION = "counter_vibration"
        val VIBRATION_LEVELS = listOf("Off", "Light", "Medium", "Strong")
        /** Present = open "All" next time; value = the task to toggle back to ("" = none). */
        private const val KEY_ALL = "counter_all_mode"
        /** Ids of default adhkar tasks whose first tap already opened the editor. */
        private const val KEY_FIRST_EDIT = "counter_first_edit_done"

        fun today(): String = LocalDate.now().toString()
    }
}
