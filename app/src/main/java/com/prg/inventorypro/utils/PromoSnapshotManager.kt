package com.prg.inventorypro.utils

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PromoSnapshotManager(context: Context, storeCode: String) {

    private val prefs = context.getSharedPreferences("promo_snapshot_$storeCode", Context.MODE_PRIVATE)

    @Volatile
    private var memTodayOfferIds: Set<String>? = null
    @Volatile
    private var memBadgeMap: Map<String, String>? = null

    private fun todayDate(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    fun saveTodaySnapshot(
        activeDiscountItemIds: Set<String>,
        endingTodayItemIds: Set<String>,
        yesterdayEndedItemIds: Set<String> = emptySet(),
        promoBadges: Map<String, String> = emptyMap()
    ) {
        val today = todayDate()
        val lastSavedDate = prefs.getString("LAST_DATE", "").orEmpty()

        val editor = prefs.edit()

        if (lastSavedDate.isNotEmpty() && lastSavedDate != today) {
            val previousTodayIds = prefs.getStringSet("TODAY_PROMO_IDS", emptySet()) ?: emptySet()
            editor.putStringSet("YESTERDAY_PROMO_IDS", HashSet(previousTodayIds))
        }

        val badgeJson = JSONObject()
        for ((k, v) in promoBadges) {
            badgeJson.put(k, v)
        }

        val activeCopy = HashSet(activeDiscountItemIds)
        val badgeCopy = HashMap(promoBadges)

        memTodayOfferIds = activeCopy
        memBadgeMap = badgeCopy

        editor.putString("LAST_DATE", today)
        editor.putLong("LAST_SYNC_MS", System.currentTimeMillis())
        editor.putStringSet("TODAY_PROMO_IDS", activeCopy)
        editor.putStringSet("ENDING_TODAY_IDS", HashSet(endingTodayItemIds))
        editor.putStringSet("SERVER_YESTERDAY_ENDED_IDS", HashSet(yesterdayEndedItemIds))
        editor.putString("PROMO_BADGE_MAP", badgeJson.toString())
        editor.apply()
    }

    fun getTodayOfferIds(): Set<String> {
        memTodayOfferIds?.let { return it }
        val loaded = HashSet(prefs.getStringSet("TODAY_PROMO_IDS", emptySet()) ?: emptySet())
        memTodayOfferIds = loaded
        return loaded
    }

    fun getEndingTodayIds(): Set<String> {
        return prefs.getStringSet("ENDING_TODAY_IDS", emptySet()) ?: emptySet()
    }

    fun getExpiredYesterdayIds(): Set<String> {
        val todayIds = getTodayOfferIds()
        val localYesterday = prefs.getStringSet("YESTERDAY_PROMO_IDS", emptySet()) ?: emptySet()
        val serverYesterday = prefs.getStringSet("SERVER_YESTERDAY_ENDED_IDS", emptySet()) ?: emptySet()
        return (localYesterday + serverYesterday) - todayIds
    }

    fun getTagRemovalIds(): Set<String> {
        return getExpiredYesterdayIds() + getEndingTodayIds()
    }

    fun getPromoBadgeMap(): Map<String, String> {
        memBadgeMap?.let { return it }
        val raw = prefs.getString("PROMO_BADGE_MAP", "").orEmpty()
        if (raw.isEmpty()) {
            memBadgeMap = emptyMap()
            return emptyMap()
        }
        val map = HashMap<String, String>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = obj.optString(key, "")
            }
        }
        memBadgeMap = map
        return map
    }

    fun getLastSyncTimeMs(): Long {
        return prefs.getLong("LAST_SYNC_MS", 0L)
    }

    fun getLastSyncDate(): String {
        return prefs.getString("LAST_DATE", "").orEmpty()
    }
}
