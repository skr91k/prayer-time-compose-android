package shakir.swalah.counter

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import shakir.swalah.BuildConfig

/**
 * Same Firestore data as the utilitykit web Counter (src/utils/counterFirebase.ts), so a Google
 * account sees the same tasks and days on both:
 *
 *   users/{uid}/counterTasks/{taskId}            name, targetCount (null = indefinite), countAtOnce, isDefault, createdAt, order?
 *   users/{uid}/counterTasks/_adhkarCreated      flag: default adhkar were seeded once
 *   users/{uid}/counterTasks/{taskId}/progress/{yyyy-MM-dd}   date, count, completed, lastUpdated
 *   users/{uid}/defaultCounter/count             value, lastUpdated (the "Quick Count" task)
 *
 * Offline: Firestore's on-disk cache is on by default on Android. Reads come from listeners (cache
 * first, then server) and writes are never awaited, so they apply locally at once and sync later.
 */
data class CounterTask(
    val id: String,
    val name: String,
    val targetCount: Int?,
    val countAtOnce: Int,
    val isDefault: Boolean,
    val createdAt: Long,
    val order: Long? = null,
)

data class DayProgress(val date: String, val count: Int, val completed: Boolean)

object CounterRepo {
    const val DEFAULT_ID = "default"
    private const val FLAG_ID = "_adhkarCreated"

    val DEFAULT_TASK = CounterTask(DEFAULT_ID, "Quick Count", null, 1, isDefault = true, createdAt = 0)

    /** Seeded once for a new account, like the web (editable / deletable). The first counts +10 per tap. */
    val DEFAULT_ADHKAR = listOf(
        "أستغفر الله",
        "اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ",
        "لَا إِلٰهَ إِلَّا اللّٰهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ",
    )

    private const val APP_NAME = "counter"

    val configured: Boolean
        get() = BuildConfig.FIREBASE_API_KEY.isNotBlank() && BuildConfig.FIREBASE_APP_ID.isNotBlank() &&
            BuildConfig.FIREBASE_PROJECT_ID.isNotBlank()

    /** Firebase is set up by hand from api.properties (no google-services.json in the public repo). */
    @Synchronized
    fun app(context: Context): FirebaseApp {
        FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }?.let { return it }
        val options = FirebaseOptions.Builder()
            .setApiKey(BuildConfig.FIREBASE_API_KEY)
            .setApplicationId(BuildConfig.FIREBASE_APP_ID)
            .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
            .setStorageBucket("${BuildConfig.FIREBASE_PROJECT_ID}.firebasestorage.app")
            .build()
        return FirebaseApp.initializeApp(context.applicationContext, options, APP_NAME)
    }

    fun auth(context: Context): FirebaseAuth = FirebaseAuth.getInstance(app(context))
    private fun db(context: Context): FirebaseFirestore = FirebaseFirestore.getInstance(app(context))

    private fun tasksRef(c: Context, uid: String) = db(c).collection("users").document(uid).collection("counterTasks")
    private fun progressRef(c: Context, uid: String, taskId: String) = tasksRef(c, uid).document(taskId).collection("progress")
    private fun defaultCountRef(c: Context, uid: String) =
        db(c).collection("users").document(uid).collection("defaultCounter").document("count")

    // ---- Tasks ----

    /** Live task list: Quick Count first, then manual order, then creation time (same sort as the web). */
    fun listenTasks(c: Context, uid: String, onTasks: (List<CounterTask>) -> Unit): ListenerRegistration =
        tasksRef(c, uid).addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            var flag = false
            val tasks = snap.documents.mapNotNull { d ->
                if (d.id == FLAG_ID) { flag = d.getBoolean("created") == true; null } else d.toTask()
            }
            // Seed only on a server answer: an empty cache doesn't mean an empty account.
            if (!snap.metadata.isFromCache) {
                if (tasks.isEmpty() && !flag) seedAdhkar(c, uid)
                else if (!flag) setFlag(c, uid)
            }
            onTasks(listOf(DEFAULT_TASK) + tasks.sortedBy { it.order ?: it.createdAt })
        }

    private fun DocumentSnapshot.toTask(): CounterTask? {
        val name = getString("name") ?: return null
        return CounterTask(
            id = id,
            name = name,
            targetCount = (get("targetCount") as? Number)?.toInt(),
            countAtOnce = (get("countAtOnce") as? Number)?.toInt()?.coerceAtLeast(1) ?: 1,
            isDefault = false,
            createdAt = (get("createdAt") as? Number)?.toLong() ?: 0,
            order = (get("order") as? Number)?.toLong(),
        )
    }

    private fun seedAdhkar(c: Context, uid: String) {
        val batch = db(c).batch()
        val now = System.currentTimeMillis()
        DEFAULT_ADHKAR.forEachIndexed { i, name ->
            batch.set(tasksRef(c, uid).document(), taskFields(name, 100, if (i == 0) 10 else 1, now + i))
        }
        batch.set(tasksRef(c, uid).document(FLAG_ID), flagFields(now))
        batch.commit()
    }

    private fun setFlag(c: Context, uid: String) {
        tasksRef(c, uid).document(FLAG_ID).set(flagFields(System.currentTimeMillis()))
    }

    private fun flagFields(now: Long) = mapOf("created" to true, "createdAt" to now, "isFlag" to true)

    private fun taskFields(name: String, target: Int?, atOnce: Int, createdAt: Long) = mapOf(
        "name" to name,
        "targetCount" to target,
        "countAtOnce" to atOnce,
        "isDefault" to false,
        "createdAt" to createdAt,
    )

    fun createTask(c: Context, uid: String, name: String, target: Int?, atOnce: Int) {
        tasksRef(c, uid).document().set(taskFields(name, target, atOnce, System.currentTimeMillis()))
    }

    fun updateTask(c: Context, uid: String, id: String, name: String, target: Int?, atOnce: Int) {
        if (id == DEFAULT_ID) return
        tasksRef(c, uid).document(id).update(mapOf("name" to name, "targetCount" to target, "countAtOnce" to atOnce))
    }

    fun deleteTask(c: Context, uid: String, id: String) {
        if (id == DEFAULT_ID) return
        tasksRef(c, uid).document(id).delete()
    }

    fun reorder(c: Context, uid: String, orderedIds: List<String>) {
        val batch = db(c).batch()
        orderedIds.forEachIndexed { i, id ->
            if (id != DEFAULT_ID) batch.update(tasksRef(c, uid).document(id), "order", i)
        }
        batch.commit()
    }

    // ---- Progress ----

    /** Live progress of one task for [month] ("yyyy-MM"), keyed by date. */
    fun listenMonth(c: Context, uid: String, taskId: String, month: String, onData: (Map<String, DayProgress>) -> Unit): ListenerRegistration =
        progressRef(c, uid, taskId)
            .whereGreaterThanOrEqualTo("date", "$month-01")
            .whereLessThanOrEqualTo("date", "$month-31")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                onData(snap.documents.mapNotNull { it.toProgress() }.associateBy { it.date })
            }

    private fun DocumentSnapshot.toProgress(): DayProgress? {
        val date = getString("date") ?: return null
        return DayProgress(date, (get("count") as? Number)?.toInt() ?: 0, getBoolean("completed") == true)
    }

    /**
     * The count to start from: the first snapshot only (cache when there is one), so our own
     * writes echoing back can't move the number while the user is tapping.
     */
    fun readCount(c: Context, uid: String, taskId: String, date: String?, onCount: (Int) -> Unit): ListenerRegistration {
        val ref = if (taskId == DEFAULT_ID) defaultCountRef(c, uid) else progressRef(c, uid, taskId).document(date ?: "")
        var reg: ListenerRegistration? = null
        var done = false
        reg = ref.addSnapshotListener { snap, err ->
            if (done || (snap == null && err == null)) return@addSnapshotListener
            done = true
            val n = if (taskId == DEFAULT_ID) snap?.get("value") else snap?.get("count")
            onCount((n as? Number)?.toInt() ?: 0)
            reg?.remove()
        }
        return reg
    }

    fun saveCount(c: Context, uid: String, task: CounterTask, date: String?, count: Int) {
        val now = System.currentTimeMillis()
        if (task.isDefault) {
            defaultCountRef(c, uid).set(mapOf("value" to count, "lastUpdated" to now))
        } else if (date != null) {
            val completed = task.targetCount != null && count >= task.targetCount
            progressRef(c, uid, task.id).document(date)
                .set(mapOf("date" to date, "count" to count, "completed" to completed, "lastUpdated" to now))
        }
    }
}
