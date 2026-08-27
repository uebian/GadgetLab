package me.bocheng.gadgetlab.configuration.ownership

import android.content.Context
import android.os.Bundle
import androidx.core.os.BundleCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import me.bocheng.gadgetlab.configuration.CurrentConfiguration
import me.bocheng.gadgetlab.configuration.FunctionIdentity
import me.bocheng.gadgetlab.function.FunctionProtocol
import java.net.URLDecoder
import java.net.URLEncoder

private val Context.managedFunctionDataStore by preferencesDataStore(
    name = "managed_functions",
)

data class ManagedFunctionKey(
    val gadgetName: String,
    val functionName: String,
)

data class ManagedFunctionRecord(
    val key: ManagedFunctionKey,
    val state: ManagedFunctionState,
    val identity: FunctionIdentity? = null,
)

enum class ManagedFunctionState {
    PENDING_CREATION,
    ACTIVE,
    PENDING_DELETION,
}

data class PreparedOwnershipChange(
    val creations: Set<ManagedFunctionKey>,
    val deletions: Set<ManagedFunctionRecord>,
)

class ManagedFunctionStore(context: Context) {
    private val dataStore = context.managedFunctionDataStore

    suspend fun reconcile(snapshot: CurrentConfiguration) {
        val current = snapshot.functionIdentities()
        dataStore.edit { preferences ->
            val records = decode(preferences[RECORDS].orEmpty())
            preferences[RECORDS] = encode(reconcileManagedFunctions(records, current))
        }
    }

    suspend fun prepareApply(
        gadgetName: String,
        createdNames: Set<String>,
        removedNames: Set<String>,
    ): PreparedOwnershipChange {
        var prepared = PreparedOwnershipChange(emptySet(), emptySet())
        dataStore.edit { preferences ->
            val records = decode(preferences[RECORDS].orEmpty()).associateByTo(
                linkedMapOf(),
                ManagedFunctionRecord::key,
            )
            val creations = createdNames.mapTo(linkedSetOf()) {
                ManagedFunctionKey(gadgetName, it)
            }
            creations.forEach { key ->
                records[key] = ManagedFunctionRecord(
                    key = key,
                    state = ManagedFunctionState.PENDING_CREATION,
                )
            }

            val removedKeys = removedNames.mapTo(linkedSetOf()) {
                ManagedFunctionKey(gadgetName, it)
            }
            val deletions = removedKeys.mapNotNullTo(linkedSetOf()) { key ->
                records[key]
                    ?.takeIf {
                        it.state == ManagedFunctionState.ACTIVE && it.identity != null
                    }
                    ?.also {
                        records[key] = it.copy(state = ManagedFunctionState.PENDING_DELETION)
                    }
            }
            preferences[RECORDS] = encode(records.values.toSet())
            prepared = PreparedOwnershipChange(creations, deletions)
        }
        return prepared
    }

    suspend fun completeApply(
        prepared: PreparedOwnershipChange,
        result: Bundle,
    ) {
        val created = result.createdFunctionIdentities()
        val deleted = result.getStringArrayList(FunctionProtocol.RESULT_DELETED_INSTANCES)
            .orEmpty()
            .toSet()
        dataStore.edit { preferences ->
            val records = decode(preferences[RECORDS].orEmpty()).associateByTo(
                linkedMapOf(),
                ManagedFunctionRecord::key,
            )
            prepared.creations.forEach { key ->
                val identity = created[key.functionName]
                if (identity == null) {
                    records.remove(key)
                } else {
                    records[key] = ManagedFunctionRecord(
                        key = key,
                        state = ManagedFunctionState.ACTIVE,
                        identity = identity,
                    )
                }
            }
            prepared.deletions.forEach { record ->
                if (record.key.functionName in deleted) {
                    records.remove(record.key)
                } else {
                    records[record.key] = record.copy(state = ManagedFunctionState.ACTIVE)
                }
            }
            preferences[RECORDS] = encode(records.values.toSet())
        }
    }

    suspend fun cancelApply(prepared: PreparedOwnershipChange) {
        dataStore.edit { preferences ->
            val records = decode(preferences[RECORDS].orEmpty()).associateByTo(
                linkedMapOf(),
                ManagedFunctionRecord::key,
            )
            prepared.creations.forEach(records::remove)
            prepared.deletions.forEach { record ->
                records[record.key] = record.copy(state = ManagedFunctionState.ACTIVE)
            }
            preferences[RECORDS] = encode(records.values.toSet())
        }
    }

    suspend fun records(): Set<ManagedFunctionRecord> =
        decode(dataStore.data.first()[RECORDS].orEmpty())

    private companion object {
        val RECORDS = stringSetPreferencesKey("managed_function_records")
    }
}

internal fun reconcileManagedFunctions(
    records: Set<ManagedFunctionRecord>,
    current: Map<ManagedFunctionKey, FunctionIdentity>,
): Set<ManagedFunctionRecord> = records.mapNotNullTo(linkedSetOf()) { record ->
    val observed = current[record.key]
    when (record.state) {
        ManagedFunctionState.PENDING_CREATION -> observed?.let {
            record.copy(state = ManagedFunctionState.ACTIVE, identity = it)
        }
        ManagedFunctionState.ACTIVE -> record.takeIf { observed == record.identity }
        ManagedFunctionState.PENDING_DELETION ->
            record.copy(state = ManagedFunctionState.ACTIVE).takeIf {
                observed == record.identity
            }
    }
}

private fun CurrentConfiguration.functionIdentities(): Map<ManagedFunctionKey, FunctionIdentity> =
    buildMap {
        gadgets.forEach { gadget ->
            gadget.functions.forEach { function ->
                function.identity?.let { identity ->
                    put(ManagedFunctionKey(gadget.name, function.name), identity)
                }
            }
        }
    }

private fun Bundle.createdFunctionIdentities(): Map<String, FunctionIdentity> =
    BundleCompat.getParcelableArrayList(
        this,
        FunctionProtocol.RESULT_CREATED_INSTANCES,
        Bundle::class.java,
    )
        .orEmpty()
        .associate { created ->
            created.getString(FunctionProtocol.INSTANCE_NAME).orEmpty() to FunctionIdentity(
                bootId = created.getString(FunctionProtocol.FUNCTION_BOOT_ID).orEmpty(),
                inode = created.getLong(FunctionProtocol.FUNCTION_INODE, -1L),
            )
        }
        .filterValues { it.bootId.isNotBlank() && it.inode >= 0L }

private fun encode(records: Set<ManagedFunctionRecord>): Set<String> =
    records.mapTo(linkedSetOf(), ::encodeRecord)

private fun decode(records: Set<String>): Set<ManagedFunctionRecord> =
    records.mapNotNullTo(linkedSetOf(), ::decodeRecord)

private fun encodeRecord(record: ManagedFunctionRecord): String = listOf(
    record.state.name,
    record.identity?.bootId.orEmpty(),
    record.identity?.inode?.toString().orEmpty(),
    encodePart(record.key.gadgetName),
    encodePart(record.key.functionName),
).joinToString("|")

private fun decodeRecord(value: String): ManagedFunctionRecord? = runCatching {
    val parts = value.split('|')
    require(parts.size == 5)
    val state = ManagedFunctionState.valueOf(parts[0])
    val identity = if (parts[1].isBlank() || parts[2].isBlank()) {
        null
    } else {
        FunctionIdentity(parts[1], parts[2].toLong())
    }
    ManagedFunctionRecord(
        key = ManagedFunctionKey(decodePart(parts[3]), decodePart(parts[4])),
        state = state,
        identity = identity,
    )
}.getOrNull()

private fun encodePart(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
private fun decodePart(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())
