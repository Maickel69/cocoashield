package com.cocoashield.app.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class UserProfile(
    val farmerName: String = DEFAULT_FARMER_NAME,
    val farmName: String = DEFAULT_FARM_NAME,
    val region: String = DEFAULT_REGION
) {
    companion object {
        const val DEFAULT_FARMER_NAME = "Maicol Alberto"
        const val DEFAULT_FARM_NAME = "Finca Cacaotera Lote 1"
        const val DEFAULT_REGION = "Napo"
    }
}

class UserPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    private fun loadProfile(): UserProfile {
        return UserProfile(
            farmerName = prefs.getString(KEY_FARMER_NAME, UserProfile.DEFAULT_FARMER_NAME)
                ?.takeIf { it.isNotBlank() } ?: UserProfile.DEFAULT_FARMER_NAME,
            farmName = prefs.getString(KEY_FARM_NAME, UserProfile.DEFAULT_FARM_NAME)
                ?.takeIf { it.isNotBlank() } ?: UserProfile.DEFAULT_FARM_NAME,
            region = prefs.getString(KEY_REGION, UserProfile.DEFAULT_REGION)
                ?.takeIf { it.isNotBlank() } ?: UserProfile.DEFAULT_REGION
        )
    }

    fun updateProfile(farmerName: String, farmName: String, region: String) {
        val cleanFarmer = farmerName.trim().ifBlank { UserProfile.DEFAULT_FARMER_NAME }
        val cleanFarm = farmName.trim().ifBlank { UserProfile.DEFAULT_FARM_NAME }
        val cleanRegion = region.trim().ifBlank { UserProfile.DEFAULT_REGION }

        prefs.edit()
            .putString(KEY_FARMER_NAME, cleanFarmer)
            .putString(KEY_FARM_NAME, cleanFarm)
            .putString(KEY_REGION, cleanRegion)
            .apply()

        _profile.update {
            UserProfile(
                farmerName = cleanFarmer,
                farmName = cleanFarm,
                region = cleanRegion
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "cocoashield_user_prefs"
        private const val KEY_FARMER_NAME = "farmer_name"
        private const val KEY_FARM_NAME = "farm_name"
        private const val KEY_REGION = "region"
    }
}
