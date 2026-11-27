package com.example.di

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.gunzRadarDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "gunzradar_settings")

/**
 * Application-scoped Hilt dependency injection module.
 *
 * Provides Firebase Auth, the named Cloud Firestore instance configured with
 * unlimited persistent local cache for offline resilience, Android connectivity
 * system services, and DataStore preferences.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

  @Provides
  @Singleton
  fun provideFirebaseAuth(): FirebaseAuth = Firebase.auth

  @Provides
  @Singleton
  fun provideFirebaseFirestore(@ApplicationContext context: Context): FirebaseFirestore {
    val databaseId = context.getString(R.string.firestore_database_id)
    val db = FirebaseFirestore.getInstance(databaseId)
    val settings =
      FirebaseFirestoreSettings.Builder()
        .setLocalCacheSettings(
          PersistentCacheSettings.newBuilder()
            .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
            .build()
        )
        .build()
    db.firestoreSettings = settings
    return db
  }

  @Provides
  @Singleton
  fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
    context.gunzRadarDataStore

  @Provides
  @Singleton
  fun provideWifiManager(@ApplicationContext context: Context): WifiManager =
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

  @Provides
  @Singleton
  fun provideConnectivityManager(@ApplicationContext context: Context): ConnectivityManager =
    context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

  @Provides
  @Singleton
  fun provideBluetoothAdapter(@ApplicationContext context: Context): BluetoothAdapter? {
    val manager =
      context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    return manager?.adapter
  }

  @Provides
  @Singleton
  fun provideNsdManager(@ApplicationContext context: Context): NsdManager? =
    context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

  @Provides
  @Singleton
  fun provideTelephonyManager(@ApplicationContext context: Context): android.telephony.TelephonyManager? =
    context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager

  @Provides
  @Singleton
  fun provideAccessibilityManager(
    @ApplicationContext context: Context,
  ): android.view.accessibility.AccessibilityManager? =
    context.applicationContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
}
