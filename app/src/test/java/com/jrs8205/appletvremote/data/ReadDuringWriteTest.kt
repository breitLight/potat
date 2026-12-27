package com.jrs8205.appletvremote.data

import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jrs8205.appletvremote.control.TvApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/** DataStore 1.2.1 kept a screen that opened during a write on the old values until something else was written. */
class ReadDuringWriteTest {

    @get:Rule val folder = TemporaryFolder()

    /** Texts only, and it can be held in the middle of a write. */
    private class HeldSerializer : Serializer<Preferences> {
        @Volatile var writing: CompletableDeferred<Unit>? = null
        @Volatile var mayFinish: CompletableDeferred<Unit>? = null
        override val defaultValue = emptyPreferences()

        override suspend fun readFrom(input: InputStream): Preferences {
            val data = DataInputStream(input)
            return mutablePreferencesOf().apply { repeat(data.readInt()) { this[stringPreferencesKey(data.readUTF())] = data.readUTF() } }
        }

        override suspend fun writeTo(t: Preferences, output: OutputStream) {
            writing?.complete(Unit)
            mayFinish?.await()
            val data = DataOutputStream(output)
            data.writeInt(t.asMap().size)
            t.asMap().forEach { (key, value) -> data.writeUTF(key.name); data.writeUTF(value as String) }
            data.flush()
        }
    }

    @Test
    fun aReaderThatStartsDuringAWriteStillSeesIt() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val file = HeldSerializer()
        val apps = AppsRepository(DataStoreFactory.create(serializer = file, scope = scope) { folder.root.resolve("settings") })
        val first = TvApp("youtube://one", "One")
        val second = TvApp("youtube://two", "Two")
        try {
            apps.saveTitle(first)

            val writing = CompletableDeferred<Unit>()
            val mayFinish = CompletableDeferred<Unit>()
            file.mayFinish = mayFinish
            file.writing = writing
            val save: Job = launch(Dispatchers.IO) { apps.saveTitle(second) }
            withTimeout(5_000) { writing.await() }

            val sawOld = CompletableDeferred<Unit>()
            val seen = CompletableDeferred<List<TvApp>>()
            val reader = launch(Dispatchers.IO) {
                apps.library.onEach { if (it.titles == listOf(first)) sawOld.complete(Unit) }.first { it.titles.size == 2 }.let { seen.complete(it.titles) }
            }
            withTimeout(5_000) { sawOld.await() }
            mayFinish.complete(Unit)
            save.join()

            assertEquals(listOf(first, second), withTimeoutOrNull(5_000) { seen.await() })
            reader.cancelAndJoin()
        } finally {
            file.mayFinish?.complete(Unit)
            coroutineContext[Job]!!.children.forEach { it.cancel() }
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }
}
