package com.example.floravault.data.repository

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.floravault.data.local.LogEntry
import com.example.floravault.data.local.LogEntryDao
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantDao
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.local.PlantGroupDao
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PlantRepository(
    private val dao: PlantDao,
    private val logDao: LogEntryDao,
    private val groupDao: PlantGroupDao
) {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val auth = FirebaseAuth.getInstance()
    private val dbRef = FirebaseDatabase.getInstance().reference

    init {
        auth.addAuthStateListener { firebaseAuth ->
            firebaseAuth.currentUser?.uid?.let { uid ->
                syncFromFirebase(uid)
                syncGroupsFromFirebase(uid)
            }
        }
    }

    fun getPlantsForUser(userId: String): LiveData<List<Plant>> = dao.getAllPlants(userId)

    suspend fun getPlantsForUserSuspend(userId: String): List<Plant> = dao.getAllPlantsSuspend(userId)

    fun getGroupsForUser(userId: String): LiveData<List<PlantGroup>> = groupDao.getAllGroups(userId)

    fun getPlantByIdLive(id: Int): LiveData<Plant?> {
        val uid = auth.currentUser?.uid ?: return MutableLiveData(null)
        return dao.getPlantByIdLive(id, uid)
    }

    fun getLogsForPlant(plantId: Int): LiveData<List<LogEntry>> {
        val uid = auth.currentUser?.uid ?: return MutableLiveData(emptyList())
        return logDao.getLogsForPlant(plantId, uid)
    }

    // ── Plant write operations ────────────────────────────────────────────────

    suspend fun insertPlant(plant: Plant): Int {
        val uid = auth.currentUser?.uid ?: return -1
        val withUser = plant.copy(userId = uid)
        val roomId = dao.insertPlant(withUser).toInt()
        val saved = withUser.copy(id = roomId)
        pushToFirebase(saved)
        return roomId
    }

    suspend fun updatePlant(plant: Plant) {
        val uid = auth.currentUser?.uid ?: return
        val withUser = plant.copy(userId = uid)
        dao.updatePlant(withUser)
        pushToFirebase(withUser)
    }

    suspend fun deletePlant(plant: Plant) {
        dao.deletePlant(plant)
        logDao.deleteLogsForPlant(plant.id)
        auth.currentUser?.uid?.let { uid ->
            plantsRef(uid).child(plant.id.toString()).removeValue()
            logsRef(uid, plant.id).removeValue()
        }
    }

    suspend fun getPlantById(id: Int): Plant? {
        val uid = auth.currentUser?.uid ?: return null
        return dao.getPlantById(id, uid)
    }

    suspend fun logWatering(plantId: Int) {
        val plant = getPlantById(plantId) ?: return
        updatePlant(plant.copy(lastWatered = System.currentTimeMillis()))
        logActivity(plantId, "Watered")
    }

    suspend fun logFertilizing(plantId: Int) {
        val plant = getPlantById(plantId) ?: return
        updatePlant(plant.copy(lastFertilized = System.currentTimeMillis()))
        logActivity(plantId, "Fertilized")
    }

    suspend fun logActivity(plantId: Int, action: String, notes: String = "") {
        val uid = auth.currentUser?.uid ?: return
        val entry = LogEntry(plantId = plantId, userId = uid, action = action, notes = notes)
        val id = logDao.insertLog(entry).toInt()
        pushLogToFirebase(entry.copy(id = id))
    }

    suspend fun updateAiAdvice(plantId: Int, advice: String) {
        val plant = getPlantById(plantId) ?: return
        updatePlant(plant.copy(aiAdvice = advice))
    }

    suspend fun updateHealthStatus(plantId: Int, isHealthy: Boolean) {
        val plant = getPlantById(plantId) ?: return
        updatePlant(plant.copy(isHealthy = isHealthy))
    }

    suspend fun clearUserData(uid: String) {
        dao.deleteAllPlantsForUser(uid)
        logDao.deleteAllLogsForUser(uid)
    }

    suspend fun getGroupById(id: Long): PlantGroup? = groupDao.getGroupById(id)

    suspend fun getPlantsByGroup(groupId: Long): List<Plant> = dao.getPlantsByGroupSuspend(groupId)

    // ── Group write operations ────────────────────────────────────────────────

    suspend fun insertGroup(
        name: String,
        colorHex: String,
        symbol: String = "CIRCLE",
        notificationsEnabled: Boolean = true,
        reminderMode: String = "NONE",
        intervalDays: Int = 7,
        hour: Int = 9,
        minute: Int = 0,
        reminderDays: String = ""
    ): Long {
        val uid = auth.currentUser?.uid ?: return -1L
        val group = PlantGroup(
            name = name,
            colorHex = colorHex,
            userId = uid,
            symbol = symbol,
            notificationsEnabled = notificationsEnabled,
            reminderMode = reminderMode,
            groupWateringIntervalDays = intervalDays,
            groupWaterReminderTimeHour = hour,
            groupWaterReminderTimeMinute = minute,
            groupWaterReminderDays = reminderDays
        )
        val id = groupDao.insertGroup(group)
        pushGroupToFirebase(group.copy(id = id))
        return id
    }

    suspend fun updateGroup(group: PlantGroup) {
        groupDao.updateGroup(group)
        pushGroupToFirebase(group)
    }

    suspend fun deleteGroup(group: PlantGroup) {
        groupDao.deleteGroup(group)
        auth.currentUser?.uid?.let { uid ->
            groupsRef(uid).child(group.id.toString()).removeValue()
        }
    }

    suspend fun assignGroup(plantIds: List<Int>, groupId: Long?) {
        if (plantIds.isEmpty()) return
        dao.updateGroupForPlants(plantIds, groupId)
        val uid = auth.currentUser?.uid ?: return
        plantIds.forEach { plantId ->
            plantsRef(uid).child(plantId.toString()).child("groupId").setValue(groupId)
        }
    }

    // ── Firebase helpers ──────────────────────────────────────────────────────

    private fun plantsRef(uid: String) =
        dbRef.child("users").child(uid).child("plants")

    private fun logsRef(uid: String, plantId: Int) =
        dbRef.child("users").child(uid).child("logs").child(plantId.toString())

    private fun groupsRef(uid: String) =
        dbRef.child("users").child(uid).child("groups")

    private fun pushToFirebase(plant: Plant) {
        auth.currentUser?.uid?.let { uid ->
            plantsRef(uid).child(plant.id.toString()).setValue(plant.toMap())
        }
    }

    private fun pushLogToFirebase(entry: LogEntry) {
        auth.currentUser?.uid?.let { uid ->
            logsRef(uid, entry.plantId).child(entry.id.toString()).setValue(
                mapOf(
                    "id" to entry.id,
                    "plantId" to entry.plantId,
                    "userId" to entry.userId,
                    "action" to entry.action,
                    "timestamp" to entry.timestamp,
                    "notes" to entry.notes
                )
            )
        }
    }

    private fun pushGroupToFirebase(group: PlantGroup) {
        auth.currentUser?.uid?.let { uid ->
            groupsRef(uid).child(group.id.toString()).setValue(
                mapOf(
                    "id" to group.id,
                    "name" to group.name,
                    "colorHex" to group.colorHex,
                    "userId" to group.userId,
                    "createdAt" to group.createdAt,
                    "symbol" to group.symbol
                )
            )
        }
    }

    private fun syncFromFirebase(uid: String) {
        plantsRef(uid).get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.hasChildren()) return@addOnSuccessListener
                val plants = snapshot.children.mapNotNull { it.toPlant(uid) }
                repoScope.launch {
                    dao.deleteAllPlantsForUser(uid)
                    plants.forEach { dao.insertPlant(it) }
                }
            }
    }

    private fun syncGroupsFromFirebase(uid: String) {
        groupsRef(uid).get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.hasChildren()) return@addOnSuccessListener
                val groups = snapshot.children.mapNotNull { it.toPlantGroup(uid) }
                repoScope.launch {
                    groups.forEach { groupDao.insertGroup(it) }
                }
            }
    }

    // ── Serialisation ─────────────────────────────────────────────────────────

    private fun DataSnapshot.toPlant(uid: String): Plant? {
        return try {
            val id = (child("id").value as? Number)?.toInt() ?: return null
            val name = child("name").getValue(String::class.java)
                ?.takeIf { it.isNotEmpty() } ?: return null
            Plant(
                id = id,
                userId = uid,
                name = name,
                species = child("species").getValue(String::class.java) ?: "",
                photoUri = child("photoUri").getValue(String::class.java) ?: "",
                dateAdded = (child("dateAdded").value as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                wateringIntervalDays = (child("wateringIntervalDays").value as? Number)
                    ?.toInt() ?: 7,
                lastWatered = (child("lastWatered").value as? Number)?.toLong() ?: 0L,
                fertilizingIntervalDays = (child("fertilizingIntervalDays").value as? Number)
                    ?.toInt() ?: 30,
                lastFertilized = (child("lastFertilized").value as? Number)?.toLong() ?: 0L,
                sizeGoal = child("sizeGoal").getValue(String::class.java) ?: "Maintain",
                lightRequirement = child("lightRequirement").getValue(String::class.java)
                    ?: "Partial shade",
                notes = child("notes").getValue(String::class.java) ?: "",
                isHealthy = child("isHealthy").getValue(Boolean::class.java) ?: true,
                aiAdvice = child("aiAdvice").getValue(String::class.java) ?: "",
                groupId = (child("groupId").value as? Number)?.toLong(),
                reminderMode = child("reminderMode").getValue(String::class.java) ?: "NONE",
                waterReminderTimeHour = (child("waterReminderTimeHour").value as? Number)?.toInt() ?: 9,
                waterReminderTimeMinute = (child("waterReminderTimeMinute").value as? Number)?.toInt() ?: 0,
                waterReminderDays = child("waterReminderDays").getValue(String::class.java) ?: "",
                fertilizeReminderTimeHour = (child("fertilizeReminderTimeHour").value as? Number)?.toInt() ?: 9,
                fertilizeReminderTimeMinute = (child("fertilizeReminderTimeMinute").value as? Number)?.toInt() ?: 0,
                fertilizeReminderDays = child("fertilizeReminderDays").getValue(String::class.java) ?: "",
                snoozedUntil = (child("snoozedUntil").value as? Number)?.toLong() ?: 0L,
                nickname = child("nickname").getValue(String::class.java)?.takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DataSnapshot.toPlantGroup(uid: String): PlantGroup? {
        return try {
            val id = (child("id").value as? Number)?.toLong() ?: return null
            val name = child("name").getValue(String::class.java)
                ?.takeIf { it.isNotEmpty() } ?: return null
            PlantGroup(
                id = id,
                name = name,
                colorHex = child("colorHex").getValue(String::class.java) ?: "#4CAF50",
                userId = uid,
                createdAt = (child("createdAt").value as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                symbol = child("symbol").getValue(String::class.java) ?: "CIRCLE"
            )
        } catch (_: Exception) {
            null
        }
    }
}

private fun Plant.toMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "userId" to userId,
    "name" to name,
    "species" to species,
    "photoUri" to photoUri,
    "dateAdded" to dateAdded,
    "wateringIntervalDays" to wateringIntervalDays,
    "lastWatered" to lastWatered,
    "fertilizingIntervalDays" to fertilizingIntervalDays,
    "lastFertilized" to lastFertilized,
    "sizeGoal" to sizeGoal,
    "lightRequirement" to lightRequirement,
    "notes" to notes,
    "isHealthy" to isHealthy,
    "aiAdvice" to aiAdvice,
    "groupId" to groupId,
    "reminderMode" to reminderMode,
    "waterReminderTimeHour" to waterReminderTimeHour,
    "waterReminderTimeMinute" to waterReminderTimeMinute,
    "waterReminderDays" to waterReminderDays,
    "fertilizeReminderTimeHour" to fertilizeReminderTimeHour,
    "fertilizeReminderTimeMinute" to fertilizeReminderTimeMinute,
    "fertilizeReminderDays" to fertilizeReminderDays,
    "snoozedUntil" to snoozedUntil,
    "nickname" to nickname
)
