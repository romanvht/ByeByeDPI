package io.github.romanvht.byedpi.utility

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.google.gson.Gson
import io.github.romanvht.byedpi.R
import io.github.romanvht.byedpi.data.Profile
import java.io.File
import java.util.UUID

object ProfileUtils {
    const val DEFAULT_PROFILE_ID = "default"

    private const val PROFILES_PREFERENCES = "byedpi_profiles"
    private const val KEY_PROFILES = "profiles"
    private const val KEY_ACTIVE_PROFILE = "active_profile"
    private const val PROFILE_PREFERENCES_PREFIX = "profile_"
    private const val PREFERENCES_SUFFIX = "_preferences"

    private val gson = Gson()

    private fun managerPreferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PROFILES_PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun getProfiles(context: Context): List<Profile> {
        val prefs = managerPreferences(context)
        val stored = prefs.getString(KEY_PROFILES, null)
        val profiles = if (stored != null) {
            runCatching {
                gson.fromJson(stored, Array<Profile>::class.java)?.toList()
            }.getOrNull()
        } else {
            null
        }

        if (!profiles.isNullOrEmpty()) return profiles

        val appContext = context.applicationContext
        val defaultProfile = Profile(
            DEFAULT_PROFILE_ID,
            appContext.getString(R.string.profile_default_name)
        )
        saveProfiles(prefs, listOf(defaultProfile))
        if (prefs.getString(KEY_ACTIVE_PROFILE, null) == null) {
            prefs.edit(commit = true) { putString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE_ID) }
        }
        return listOf(defaultProfile)
    }

    @Synchronized
    fun getActiveProfileId(context: Context): String {
        val profiles = getProfiles(context)
        val prefs = managerPreferences(context)
        val activeId = prefs.getString(KEY_ACTIVE_PROFILE, null)
            ?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.first().id

        if (prefs.getString(KEY_ACTIVE_PROFILE, null) != activeId) {
            prefs.edit(commit = true) { putString(KEY_ACTIVE_PROFILE, activeId) }
        }
        return activeId
    }

    fun getActiveProfile(context: Context): Profile {
        val activeId = getActiveProfileId(context)
        return getProfiles(context).firstOrNull { it.id == activeId } ?: Profile(
            DEFAULT_PROFILE_ID,
            context.getString(R.string.profile_default_name)
        )
    }

    @Synchronized
    fun setActiveProfile(context: Context, profileId: String) {
        val profiles = getProfiles(context)
        if (profiles.none { it.id == profileId }) return
        managerPreferences(context).edit(commit = true) {
            putString(KEY_ACTIVE_PROFILE, profileId)
        }
    }

    @Synchronized
    fun createProfile(context: Context, name: String): Profile {
        val trimmed = name.trim()
        val profile = Profile(
            id = UUID.randomUUID().toString().replace("-", ""),
            name = trimmed
        )
        val profiles = getProfiles(context)
        saveProfiles(managerPreferences(context), profiles + profile)
        return profile
    }

    @Synchronized
    fun renameProfile(context: Context, profileId: String, name: String): Boolean {
        val profiles = getProfiles(context).toMutableList()
        val index = profiles.indexOfFirst { it.id == profileId }
        if (index == -1) return false

        profiles[index] = profiles[index].copy(name = name.trim())
        saveProfiles(managerPreferences(context), profiles)
        return true
    }

    @Synchronized
    fun deleteProfile(context: Context, profileId: String): Boolean {
        val profiles = getProfiles(context).toMutableList()
        if (profiles.size <= 1) return false
        if (profiles.none { it.id == profileId }) return false

        val wasActive = getActiveProfileId(context) == profileId
        profiles.removeAll { it.id == profileId }
        saveProfiles(managerPreferences(context), profiles)

        if (wasActive) {
            val fallback = profiles.firstOrNull { it.id == DEFAULT_PROFILE_ID } ?: profiles.first()
            managerPreferences(context).edit(commit = true) {
                putString(KEY_ACTIVE_PROFILE, fallback.id)
            }
        }

        clearProfileData(context, profileId)
        return true
    }

    fun profileNameExists(context: Context, name: String, exceptId: String? = null): Boolean {
        val trimmed = name.trim()
        return getProfiles(context).any {
            it.id != exceptId && it.name.equals(trimmed, ignoreCase = true)
        }
    }

    fun preferencesNameForProfile(context: Context, profileId: String): String =
        if (profileId == DEFAULT_PROFILE_ID) {
            context.packageName + PREFERENCES_SUFFIX
        } else {
            "$PROFILE_PREFERENCES_PREFIX${profileId}$PREFERENCES_SUFFIX"
        }

    fun getPreferencesForProfile(context: Context, profileId: String): SharedPreferences =
        if (profileId == DEFAULT_PROFILE_ID) {
            PreferenceManager.getDefaultSharedPreferences(context)
        } else {
            context.getSharedPreferences(
                preferencesNameForProfile(context, profileId),
                Context.MODE_PRIVATE
            )
        }

    fun profileFile(context: Context, profileId: String, baseName: String, extension: String): File {
        val fileName = if (profileId == DEFAULT_PROFILE_ID) {
            "$baseName.$extension"
        } else {
            "${baseName}_${profileId}.$extension"
        }
        return File(context.filesDir, fileName)
    }

    fun activeProfileFile(context: Context, baseName: String, extension: String): File =
        profileFile(context, getActiveProfileId(context), baseName, extension)

    private fun saveProfiles(prefs: SharedPreferences, profiles: List<Profile>) {
        prefs.edit(commit = true) {
            putString(KEY_PROFILES, gson.toJson(profiles))
        }
    }

    private fun clearProfileData(context: Context, profileId: String) {
        val appContext = context.applicationContext
        val prefsName = preferencesNameForProfile(appContext, profileId)
        if (profileId == DEFAULT_PROFILE_ID) {
            appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit(commit = true) {
                clear()
            }
        } else {
            appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit(commit = true) {
                clear()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appContext.deleteSharedPreferences(prefsName)
            }
        }
        profileFile(appContext, profileId, "domain_lists", "json").delete()
        profileFile(appContext, profileId, "proxy_test_results", "json").delete()
    }
}
