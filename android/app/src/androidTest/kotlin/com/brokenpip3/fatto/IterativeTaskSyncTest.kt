package com.brokenpip3.fatto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.brokenpip3.fatto.data.NextTasksSelector
import com.brokenpip3.fatto.data.SettingsRepository
import com.brokenpip3.fatto.data.SettingsRepositoryImpl
import com.brokenpip3.fatto.data.SyncCredentials
import com.brokenpip3.fatto.data.SyncType
import com.brokenpip3.fatto.data.TaskContextMatcher
import com.brokenpip3.fatto.data.TaskRepository
import com.brokenpip3.fatto.data.filter.TaskFilterExpressionParser
import com.brokenpip3.fatto.data.model.toEditPatch
import com.brokenpip3.fatto.data.model.toModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.taskchampion_android.IterationBaseline
import uniffi.taskchampion_android.IterationEdit
import uniffi.taskchampion_android.ReplicaWrapper
import uniffi.taskchampion_android.StringEdit
import uniffi.taskchampion_android.TaskStatus
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class IterativeTaskSyncTest {
    @Test
    fun syncsFromBothCliVersionsWithIterationWritingOffAndOn() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val args = InstrumentationRegistry.getArguments()
            val oldClient = args.getString("legacyClient")
            val newClient = args.getString("iterationMatrixClient")
            assumeTrue("Requires separate CLI-seeded 3.5 and 3.6 local sync groups", oldClient != null && newClient != null)
            val writing = MutableStateFlow(false)

            suspend fun testReplica(
                client: String,
                secret: String,
                check: suspend (TaskRepository) -> Unit,
            ) {
                val directory = Files.createTempDirectory(context.cacheDir.toPath(), "cli-sync-matrix-").toFile()
                val settings =
                    object : SettingsRepository by SettingsRepositoryImpl(context) {
                        override val iterationWritingEnabled = writing

                        override fun getSyncType() = SyncType.SERVER

                        override fun getCredentials() = SyncCredentials("http://10.0.2.2:8080", client, secret)

                        override fun hasCredentials() = true
                    }
                try {
                    val repository = TaskRepository(context, settings, directory, requestCalendarExport = {})
                    repository.init()
                    repository.sync()
                    check(repository)
                    repository.sync()
                } finally {
                    directory.deleteRecursively()
                }
            }

            testReplica(requireNotNull(oldClient), "fatto-legacy-test") { repository ->
                val ordinary = repository.tasks.value.single()
                assertEquals(TaskStatus.Pending, ordinary.status)
                repository.completeTask(ordinary.uuid, sync = false)
                assertEquals(TaskStatus.Completed, repository.tasks.value.single().status)
            }

            testReplica(requireNotNull(newClient), "fatto-iterative-test") { repository ->
                val original = repository.tasks.value.single()
                assertEquals(TaskStatus.Iterative, original.status)
                repository.completeTask(original.uuid, sync = false)
                val successor = repository.tasks.value.single { it.status == TaskStatus.Iterative }
                assertEquals(TaskStatus.Completed, repository.tasks.value.single { it.uuid == original.uuid }.status)
                val edit =
                    successor.toEditPatch(successor).copy(
                        due = StringEdit.Check(successor.nativeDates["due"]),
                        scheduled = StringEdit.Check(successor.nativeDates["scheduled"]),
                        wait = StringEdit.Check(successor.nativeDates["wait"]),
                    )
                val baseline = IterationBaseline("daily", "fixed")
                val weekly = IterationEdit.Set("weekly", null)
                assertTrue(runCatching { repository.editIteration(edit, baseline, weekly) }.isFailure)
                assertEquals("daily", repository.tasks.value.single { it.uuid == successor.uuid }.udas["iter"])
                writing.value = true
                repository.editIteration(edit, baseline, weekly)
                assertEquals("weekly", repository.tasks.value.single { it.uuid == successor.uuid }.udas["iter"])
            }
        }

    @Test
    fun completesCliIterationAndKeepsTheNextLocalDueTime() {
        val registry = InstrumentationRegistry.getInstrumentation()
        val client = InstrumentationRegistry.getArguments().getString("iterativeClient")
        assumeTrue("Requires a local sync group seeded with one fixed daily CLI iteration", client != null)
        val clientId = requireNotNull(client)
        val directory = Files.createTempDirectory(registry.targetContext.cacheDir.toPath(), "iterative-sync-").toFile()
        val replica = ReplicaWrapper.newOnDisk(directory.path)
        val url = "http://10.0.2.2:8080"
        val secret = "fatto-iterative-android-test"
        try {
            replica.sync(url, clientId, secret)
            val original = replica.allTaskData().single().toModel()
            assertEquals(TaskStatus.Iterative, original.status)
            assertNull(original.recurrence)
            assertEquals(listOf(original), NextTasksSelector.nextTasks(listOf(original), 1))
            for (filter in listOf("+ITERATIVE", "+PENDING")) {
                assertTrue(TaskContextMatcher.matches(original, TaskFilterExpressionParser.parse(filter).getOrThrow()))
            }
            val nextDue = Instant.parse(requireNotNull(original.due)).atZone(ZoneId.systemDefault()).plusDays(1).toInstant()

            replica.transitionOccurrence(original.uuid, TaskStatus.Completed, true)
            replica.sync(url, clientId, secret)

            val tasks = replica.allTaskData()
            assertEquals(2, tasks.size)
            assertEquals(TaskStatus.Completed, tasks.single { it.uuid == original.uuid }.status)
            val next = tasks.single { it.status == TaskStatus.Iterative }
            assertEquals(nextDue, Instant.parse(requireNotNull(next.due)))
        } finally {
            replica.destroy()
            directory.deleteRecursively()
        }
    }
}
