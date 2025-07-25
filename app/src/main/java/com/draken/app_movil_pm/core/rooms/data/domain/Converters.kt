// ✅ CORREGIDO - Converters.kt
package com.draken.app_movil_pm.core.rooms.data.domain

import androidx.room.TypeConverter
import com.draken.app_movil_pm.core.domain.model.CharacterIcon
import com.draken.app_movil_pm.core.domain.model.CharacterIconUrl
import com.draken.app_movil_pm.core.domain.model.QueryType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Date

class Converters {

    private val gson = Gson()

    // ✅ Date Converters
    @TypeConverter
    fun fromTimestamp(value: Long?): Date? {
        return value?.let { Date(it) }
    }

    @TypeConverter
    fun dateToTimestamp(date: Date?): Long? {
        return date?.time
    }

    // ✅ QueryType Converters
    @TypeConverter
    fun fromQueryType(queryType: QueryType): String {
        return queryType.name
    }

    @TypeConverter
    fun toQueryType(queryType: String): QueryType {
        return try {
            QueryType.valueOf(queryType)
        } catch (e: Exception) {
            QueryType.NO_SPECIFIED
        }
    }

    // ✅ CharacterIcon Converters
    @TypeConverter
    fun fromCharacterIcon(characterIcon: CharacterIcon): String {
        return gson.toJson(characterIcon)
    }

    @TypeConverter
    fun toCharacterIcon(data: String): CharacterIcon {
        return try {
            val type = object : TypeToken<CharacterIcon>() {}.type
            gson.fromJson(data, type) ?: CharacterIcon()
        } catch (e: Exception) {
            android.util.Log.e("Converters", "Error converting CharacterIcon: ${e.message}")
            CharacterIcon() // Default value
        }
    }

    // ✅ CharacterIconUrl Converters (si se necesita)
    @TypeConverter
    fun fromCharacterIconUrl(iconUrl: CharacterIconUrl?): String? {
        return iconUrl?.let { gson.toJson(it) }
    }

    @TypeConverter
    fun toCharacterIconUrl(data: String?): CharacterIconUrl? {
        return try {
            data?.let {
                val type = object : TypeToken<CharacterIconUrl>() {}.type
                gson.fromJson(it, type)
            }
        } catch (e: Exception) {
            android.util.Log.e("Converters", "Error converting CharacterIconUrl: ${e.message}")
            null
        }
    }
}