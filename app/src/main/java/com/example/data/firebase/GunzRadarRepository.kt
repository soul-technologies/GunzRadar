package com.example.data.firebase

import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.KnownDeviceRecord
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.UserProfile
import com.example.domain.model.WifiNetworkItem
import com.example.domain.model.WifiSnapshotRecord
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Cloud Firestore repository backed by the named enterprise database and offline disk cache.
 *
 * Every collection and document path is strictly scoped under `/users/{userId}/...`
 * and aligns 1:1 with `firestore.rules` and `firebase-blueprint.json`.
 */
@Singleton
class GunzRadarRepository
@Inject
constructor(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth,
) {

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

  private fun userDoc(uid: String) = db.collection("users").document(uid)

  /**
   * Ensures a `/users/{userId}` document exists upon sign-in without overwriting
   * existing preferences if already present.
   */
  suspend fun ensureUserProfile(
    preferredLanguage: String = "system",
    dailyRemindersEnabled: Boolean = true,
    reminderHour: Int = 20,
  ): Result<Unit> {
    var docPath = "users/unauthenticated"
    return try {
      val uid = requireUserId()
      val ref = userDoc(uid)
      docPath = ref.path
      val existing = ref.get().await()
      if (!existing.exists()) {
        val displayName = auth.currentUser?.displayName?.take(80)
        val payload =
          mapOf(
              "userId" to uid,
              "displayName" to displayName,
              "preferredLanguage" to
                if (preferredLanguage in setOf("system", "en", "ar")) preferredLanguage else "system",
              "dailyRemindersEnabled" to dailyRemindersEnabled,
              "reminderHour" to reminderHour.coerceIn(0, 23).toLong(),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            .filterValues { it != null }
        ref.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  /**
   * Observes the authenticated user's profile document in real time (and from local cache).
   */
  fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
    if (auth.currentUser == null) {
      emit(null)
      return@flow
    }
    val path = "users/$userId"
    emitAll(
      userDoc(userId)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(
              UserProfile::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          } else {
            null
          }
        }
        .catch { error ->
          logStreamErrorIfSameUser(error, userId, OperationType.GET, path)
          throw error
        }
    )
  }

  /**
   * Updates user preferences in `/users/{userId}`.
   */
  suspend fun updateUserPreferences(
    userId: String,
    preferredLanguage: String,
    dailyRemindersEnabled: Boolean,
    reminderHour: Int,
  ): Result<Unit> {
    val path = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val validLang = if (preferredLanguage in setOf("system", "en", "ar")) preferredLanguage else "system"
      val ref = userDoc(uid)
      val existing = ref.get().await()
      if (!existing.exists()) {
        return ensureUserProfile(validLang, dailyRemindersEnabled, reminderHour)
      }
      ref
        .update(
          mapOf(
            "preferredLanguage" to validLang,
            "dailyRemindersEnabled" to dailyRemindersEnabled,
            "reminderHour" to reminderHour.coerceIn(0, 23).toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  /**
   * Observes saved Wi-Fi radar snapshots for [userId].
   */
  fun observeWifiSnapshots(userId: String): Flow<List<WifiSnapshotRecord>> = flow {
    if (auth.currentUser == null) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$userId/wifi_snapshots"
    emitAll(
      userDoc(userId)
        .collection("wifi_snapshots")
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(50)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            WifiSnapshotRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          logStreamErrorIfSameUser(error, userId, OperationType.LIST, path)
          throw error
        }
    )
  }

  /**
   * Saves a scanned Wi-Fi access point snapshot to Firestore (works offline via disk cache).
   */
  suspend fun saveWifiSnapshot(userId: String, item: WifiNetworkItem, note: String? = null): Result<Unit> {
    var path = "users/$userId/wifi_snapshots"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val docRef = userDoc(uid).collection("wifi_snapshots").document()
      path = docRef.path
      val safeSsid = item.ssid.trim().ifBlank { "Hidden Network" }.take(64)
      val safeBssid = item.bssid.trim().ifBlank { "00:00:00:00:00:00" }.take(32)
      val safeNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(200)
      val payload =
        mapOf(
            "userId" to uid,
            "ssid" to safeSsid,
            "bssid" to safeBssid,
            "signalDbm" to item.signalDbm.coerceIn(-120, 0).toLong(),
            "channel" to item.channel.coerceIn(1, 233).toLong(),
            "frequencyMhz" to item.frequencyMhz.coerceIn(2400, 7200).toLong(),
            "encryption" to item.encryption.label.take(32),
            "note" to safeNote,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          .filterValues { it != null }
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  /**
   * Deletes a saved Wi-Fi snapshot.
   */
  suspend fun deleteWifiSnapshot(userId: String, snapshotId: String): Result<Unit> {
    val path = "users/$userId/wifi_snapshots/$snapshotId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
      require(snapshotId.isNotBlank())
      userDoc(uid).collection("wifi_snapshots").document(snapshotId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  /**
   * Observes saved Public Wi-Fi Shield reports for [userId].
   */
  fun observeShieldReports(userId: String): Flow<List<ShieldReportRecord>> = flow {
    if (auth.currentUser == null) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$userId/shield_reports"
    emitAll(
      userDoc(userId)
        .collection("shield_reports")
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(30)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            ShieldReportRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          logStreamErrorIfSameUser(error, userId, OperationType.LIST, path)
          throw error
        }
    )
  }

  /**
   * Persists a Public Wi-Fi Shield audit report and updates `lastShieldScore` on the user profile.
   */
  suspend fun saveShieldReport(userId: String, audit: ShieldAuditResult): Result<Unit> {
    var path = "users/$userId/shield_reports"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val docRef = userDoc(uid).collection("shield_reports").document()
      path = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "networkName" to audit.networkName.trim().ifBlank { "Wi-Fi Network" }.take(64),
          "safetyScore" to audit.safetyScore.coerceIn(0, 100).toLong(),
          "encryptionType" to audit.encryptionType.label.take(32),
          "captivePortalDetected" to audit.captivePortalDetected,
          "dnsSummary" to audit.dnsSummary.trim().ifBlank { "Standard DNS" }.take(120),
          "httpsHealthy" to audit.httpsHealthy,
          "summaryText" to audit.summaryText.trim().ifBlank { "Audit completed" }.take(400),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()

      // Best-effort profile score sync
      val userRef = userDoc(uid)
      if (userRef.get().await().exists()) {
        userRef
          .update(
            mapOf(
              "lastShieldScore" to audit.safetyScore.coerceIn(0, 100).toLong(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  /**
   * Deletes a saved Public Wi-Fi Shield report.
   */
  suspend fun deleteShieldReport(userId: String, reportId: String): Result<Unit> {
    val path = "users/$userId/shield_reports/$reportId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
      require(reportId.isNotBlank())
      userDoc(uid).collection("shield_reports").document(reportId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  /**
   * Observes labeled home network devices for [userId].
   */
  fun observeKnownDevices(userId: String): Flow<List<KnownDeviceRecord>> = flow {
    if (auth.currentUser == null) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$userId/known_devices"
    emitAll(
      userDoc(userId)
        .collection("known_devices")
        .orderBy("updatedAt", Query.Direction.DESCENDING)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            KnownDeviceRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          logStreamErrorIfSameUser(error, userId, OperationType.LIST, path)
          throw error
        }
    )
  }

  /**
   * Creates or updates a friendly label for a discovered LAN device.
   */
  suspend fun upsertKnownDevice(
    userId: String,
    ipAddress: String,
    deviceName: String,
    customLabel: String,
    trusted: Boolean,
  ): Result<Unit> {
    val docId = SubnetHelper.sanitizeDeviceId(ipAddress)
    val path = "users/$userId/known_devices/$docId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val safeIp = ipAddress.trim().take(45)
      require(safeIp.length >= 7) { "Invalid IP address" }
      val safeName = deviceName.trim().ifBlank { safeIp }.take(80)
      val safeLabel = customLabel.trim().ifBlank { safeName }.take(60)
      val docRef = userDoc(uid).collection("known_devices").document(docId)
      val snapshot = docRef.get().await()
      if (snapshot.exists()) {
        docRef
          .update(
            mapOf(
              "deviceName" to safeName,
              "customLabel" to safeLabel,
              "trusted" to trusted,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } else {
        docRef
          .set(
            mapOf(
              "userId" to uid,
              "ipAddress" to safeIp,
              "deviceName" to safeName,
              "customLabel" to safeLabel,
              "trusted" to trusted,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  /**
   * Deletes a labeled home network device.
   */
  suspend fun deleteKnownDevice(userId: String, deviceId: String): Result<Unit> {
    val path = "users/$userId/known_devices/$deviceId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
      require(deviceId.isNotBlank())
      userDoc(uid).collection("known_devices").document(deviceId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  private fun logStreamErrorIfSameUser(
    error: Throwable,
    userId: String,
    operationType: OperationType,
    path: String,
  ) {
    val firestoreError =
      generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    val toLog = firestoreError ?: (error as? Exception)
    if (toLog != null && auth.currentUser?.uid == userId) {
      handleFirestoreError(toLog, operationType, path)
    }
  }
}
