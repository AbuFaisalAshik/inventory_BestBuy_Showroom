package com.prg.inventorypro.api

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.prg.inventorypro.model.*
import com.prg.inventorypro.utils.Constants
import com.prg.inventorypro.utils.CryptoHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object PrgApiClient {
    private val gson = Gson()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        })
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // In-memory fast caches (TTL = 2 minutes for live detail, 5 minutes for bulk promos)
    private data class CachedEntry<T>(val value: T, val timestampMs: Long)

    private const val DETAIL_CACHE_TTL_MS = 2 * 60 * 1000L
    private const val PROMO_CACHE_TTL_MS = 5 * 60 * 1000L

    private val detailCache = ConcurrentHashMap<String, CachedEntry<ItemDetail>>()
    private val promoCache = ConcurrentHashMap<String, CachedEntry<List<Promotion>>>()
    @Volatile
    private var bulkPromoLoadedStore: String = ""
    @Volatile
    private var bulkPromoLoadedAtMs: Long = 0L

    private fun cacheKey(storeCode: String, itemCode: String): String = "$storeCode|$itemCode"

    fun primeBulkPromotions(storeCode: String, groupedPromos: Map<String, List<Promotion>>) {
        val now = System.currentTimeMillis()
        // Clear old entries for this store before priming
        val prefix = "$storeCode|"
        val iter = promoCache.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next().startsWith(prefix)) {
                iter.remove()
            }
        }
        for ((itemId, promos) in groupedPromos) {
            promoCache[cacheKey(storeCode, itemId)] = CachedEntry(promos, now)
        }
        bulkPromoLoadedStore = storeCode
        bulkPromoLoadedAtMs = now
    }

    fun getCachedItemDetail(storeCode: String, itemCode: String): ItemDetail? {
        val entry = detailCache[cacheKey(storeCode, itemCode)] ?: return null
        return if (System.currentTimeMillis() - entry.timestampMs <= DETAIL_CACHE_TTL_MS) {
            entry.value
        } else {
            null
        }
    }

    fun getCachedPromotions(storeCode: String, itemCode: String): List<Promotion>? {
        val now = System.currentTimeMillis()
        val entry = promoCache[cacheKey(storeCode, itemCode)]
        if (entry != null && now - entry.timestampMs <= PROMO_CACHE_TTL_MS) {
            return entry.value
        }
        // If bulk promos for this store are fresh and this item isn't in the map, it has no active promo
        if (bulkPromoLoadedStore == storeCode && now - bulkPromoLoadedAtMs <= PROMO_CACHE_TTL_MS) {
            return emptyList()
        }
        return null
    }

    fun clearItemCaches() {
        detailCache.clear()
        promoCache.clear()
        bulkPromoLoadedStore = ""
        bulkPromoLoadedAtMs = 0L
    }

    private fun executeGetSync(sql: String): String {
        val encodedSql = URLEncoder.encode(sql, "UTF-8")
        val request = Request.Builder()
            .url(Constants.GET_URL + encodedSql)
            .addHeader("tokenNo", Constants.TOKEN)
            .addHeader("conStr", Constants.CONN_STRING)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Server error: ${response.code}")
            }
            return response.body?.string() ?: throw Exception("Empty response")
        }
    }

    private suspend fun executePost(sql: String): Boolean = withContext(Dispatchers.IO) {
        val jsonObj = JSONObject().apply {
            val queriesArr = JSONArray().apply { put(sql) }
            put("queries", queriesArr)
            put("query", sql)
        }
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = jsonObj.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url(Constants.POST_URL)
            .addHeader("tokenNo", Constants.TOKEN)
            .addHeader("conStr", Constants.CONN_STRING)
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            response.isSuccessful
        }
    }

    private fun unwrapJsonArray(elem: JsonElement?): JsonArray? {
        if (elem == null || elem.isJsonNull) return null
        return when {
            elem.isJsonArray -> elem.asJsonArray
            elem.isJsonObject -> {
                val obj = elem.asJsonObject
                val candidate = obj.get("table")
                    ?: obj.get("Table")
                    ?: obj.get("data")
                    ?: obj.get("Data")
                unwrapJsonArray(candidate)
            }
            elem.isJsonPrimitive && elem.asJsonPrimitive.isString -> {
                val inner = elem.asString.trim()
                if (inner.startsWith("[") || inner.startsWith("{")) {
                    unwrapJsonArray(JsonParser.parseString(inner))
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private suspend fun <T> queryTableList(sql: String, arrayClass: Class<Array<T>>): List<T> =
        withContext(Dispatchers.IO) {
            val raw = executeGetSync(sql).trim()
            if (raw.isEmpty()) return@withContext emptyList()
            val arr = unwrapJsonArray(JsonParser.parseString(raw)) ?: return@withContext emptyList()
            gson.fromJson(arr, arrayClass)?.toList().orEmpty()
        }

    suspend fun login(userId: String, plainPassword: String): User? {
        val cleanId = userId.trim().replace("'", "''")
        val passDefaultRaw = CryptoHelper.encryptPassword(plainPassword, useDefaultBase64 = true)
        val passDefaultTrimmed = passDefaultRaw.trim().replace("'", "''")
        val passDefaultEscaped = passDefaultRaw.replace("'", "''")
        val passNoWrap = CryptoHelper.encryptPassword(plainPassword, useDefaultBase64 = false).replace("'", "''")
        val plainEscaped = plainPassword.replace("'", "''")

        val sql = "SELECT USER_TEXT ID, USER_NAME NAME, SITE_ID CODE " +
                "FROM FC.T_ACCOUNTS_USERS " +
                "WHERE UPPER(TRIM(USER_TEXT))=UPPER('$cleanId') " +
                "AND (USER_PASS='$passDefaultEscaped' OR USER_PASS='$passDefaultTrimmed' OR USER_PASS='$passNoWrap' OR USER_PASS='$plainEscaped') " +
                "AND ACTIVE='Y'"
        return queryTableList(sql, Array<User>::class.java).firstOrNull()
    }

    suspend fun getStores(userId: String): List<Store> {
        val sql = "SELECT T.OID CODE, T.DEPOT_NAME NAME, T.ADD1 ADDRESS " +
                "FROM PPL.TLB_DEPOT T " +
                "INNER JOIN PPL.TLB_USER_DEPOT UD ON T.OID=UD.DEPOT_ID " +
                "AND UD.USER_ID='$userId' AND UD.ACTIVE='Y' ORDER BY T.OID ASC"
        return queryTableList(sql, Array<Store>::class.java)
    }

    suspend fun getStoreItems(storeCode: String): List<Item> {
        val sql = "SELECT D.DEPOT_ID STORE_CODE, D.DEPOT_ITEM CODE, IM.ITEM_NAME NAME, " +
                "IM.BAR_CODE, D.DEPOT_BL, IM.ITEM_MRP " +
                "FROM PPL.DEPOT_BALLANCE D " +
                "INNER JOIN PPL.ITEM_MASTER IM ON D.DEPOT_ITEM=IM.ITEM_ID " +
                "WHERE D.DEPOT_ID='$storeCode' ORDER BY D.DEPOT_ITEM ASC"
        return queryTableList(sql, Array<Item>::class.java)
    }

    suspend fun getItemDetail(storeCode: String, itemCode: String): ItemDetail? {
        val sql = "SELECT D.DEPOT_ITEM CODE, IM.ITEM_NAME NAME, IM.BAR_CODE, " +
                "IM.ITEM_MRP MRP, D.DEPOT_BL STOCK, S.SPLR_NAME VENDOR " +
                "FROM PPL.DEPOT_BALLANCE D " +
                "INNER JOIN PPL.ITEM_MASTER IM ON D.DEPOT_ITEM=IM.ITEM_ID " +
                "INNER JOIN SCM.T_SPLR S ON IM.SUPP_TEXT=S.SPLR_TEXT " +
                "WHERE D.DEPOT_ID='$storeCode' AND D.DEPOT_ITEM='$itemCode' " +
                "ORDER BY D.DEPOT_ITEM ASC"
        val detail = queryTableList(sql, Array<ItemDetail>::class.java).firstOrNull()
        if (detail != null) {
            detailCache[cacheKey(storeCode, itemCode)] = CachedEntry(detail, System.currentTimeMillis())
        }
        return detail
    }

    suspend fun getItemPromotions(storeCode: String, itemCode: String): List<Promotion> {
        val sql = "SELECT PROGRAMM_NAME, ITEM_FQNTY F_QTY, ITEM_TQNTY T_QTY, " +
                "ITEM_COMM D_PER, ITEM_COMM_AMNT D_TK, F_DATE, T_DATE, FREE_ITEM, P_TYPE " +
                "FROM (SELECT I.PROGRAMM_NAME, I.ITEM_FQNTY, I.ITEM_TQNTY, I.ITEM_COMM, " +
                "I.ITEM_COMM_AMNT, I.F_DATE, I.T_DATE, I.FREE_ITEM, 'Qty' P_TYPE " +
                "FROM PPL.ITEM_COMM1 I INNER JOIN PPL.ITEM_COM_DEPOT D " +
                "ON I.PROGRAMM_ID=D.PROGRAMM_ID AND D.DEPOT_ID='$storeCode' " +
                "WHERE TRUNC(I.T_DATE)>=TRUNC(SYSDATE) AND I.ITEM_ID='$itemCode' " +
                "UNION ALL SELECT I.PROGRAMM_NAME, I.ITEM_FQNTY, I.ITEM_TQNTY, I.ITEM_COMM, " +
                "I.ITEM_COMM_AMNT, I.F_DATE, I.T_DATE, I.FREE_ITEM, 'Amount' P_TYPE " +
                "FROM PPL.DO_COMM I INNER JOIN PPL.ITEM_COM_DEPOT D " +
                "ON I.PROGRAMM_ID=D.PROGRAMM_ID AND D.DEPOT_ID='$storeCode' " +
                "WHERE TRUNC(I.T_DATE)>=TRUNC(SYSDATE) AND I.ITEM_ID='$itemCode') " +
                "ORDER BY P_TYPE, PROGRAMM_NAME ASC"
        val promos = queryTableList(sql, Array<Promotion>::class.java)
        promoCache[cacheKey(storeCode, itemCode)] = CachedEntry(promos, System.currentTimeMillis())
        return promos
    }

    /**
     * পুরো শোরুমের সব অফারের পূর্ণ তথ্য মাত্র ১টি SQL কোয়েরিতে নিয়ে আসে,
     * যাতে স্ক্যান বা ট্যাপ করার সাথে সাথেই (০ মিলিসেকেন্ডে) ডিসকাউন্ট দাম দেখানো যায়।
     */
    suspend fun getStorePromotionsBulk(storeCode: String): List<StorePromoEntry> {
        val sql = "SELECT ITEM_ID, PROGRAMM_NAME, F_QTY, T_QTY, D_PER, D_TK, F_DATE, T_DATE, FREE_ITEM, P_TYPE, STATUS FROM (" +
                "SELECT I.ITEM_ID, I.PROGRAMM_NAME, I.ITEM_FQNTY F_QTY, I.ITEM_TQNTY T_QTY, " +
                "I.ITEM_COMM D_PER, I.ITEM_COMM_AMNT D_TK, I.F_DATE, I.T_DATE, I.FREE_ITEM, 'Qty' P_TYPE, " +
                "CASE WHEN TRUNC(I.T_DATE) < TRUNC(SYSDATE) THEN 'YESTERDAY_ENDED' " +
                "WHEN TRUNC(I.T_DATE) = TRUNC(SYSDATE) THEN 'ENDING_TODAY' " +
                "WHEN I.F_DATE IS NOT NULL AND TRUNC(I.F_DATE) > TRUNC(SYSDATE) THEN 'FUTURE' " +
                "ELSE 'ACTIVE' END STATUS " +
                "FROM PPL.ITEM_COMM1 I INNER JOIN PPL.ITEM_COM_DEPOT D " +
                "ON I.PROGRAMM_ID=D.PROGRAMM_ID AND D.DEPOT_ID='$storeCode' " +
                "WHERE TRUNC(I.T_DATE)>=TRUNC(SYSDATE)-1 " +
                "UNION ALL " +
                "SELECT I.ITEM_ID, I.PROGRAMM_NAME, I.ITEM_FQNTY F_QTY, I.ITEM_TQNTY T_QTY, " +
                "I.ITEM_COMM D_PER, I.ITEM_COMM_AMNT D_TK, I.F_DATE, I.T_DATE, I.FREE_ITEM, 'Amount' P_TYPE, " +
                "CASE WHEN TRUNC(I.T_DATE) < TRUNC(SYSDATE) THEN 'YESTERDAY_ENDED' " +
                "WHEN TRUNC(I.T_DATE) = TRUNC(SYSDATE) THEN 'ENDING_TODAY' " +
                "WHEN I.F_DATE IS NOT NULL AND TRUNC(I.F_DATE) > TRUNC(SYSDATE) THEN 'FUTURE' " +
                "ELSE 'ACTIVE' END STATUS " +
                "FROM PPL.DO_COMM I INNER JOIN PPL.ITEM_COM_DEPOT D " +
                "ON I.PROGRAMM_ID=D.PROGRAMM_ID AND D.DEPOT_ID='$storeCode' " +
                "WHERE TRUNC(I.T_DATE)>=TRUNC(SYSDATE)-1)"
        return queryTableList(sql, Array<StorePromoEntry>::class.java)
    }

    suspend fun saveStockQty(
        storeCode: String,
        itemCode: String,
        goodQty: String,
        badQty: String,
        depotBalance: String,
        userId: String
    ): Boolean {
        val sql = "INSERT INTO PPL.DAY_STOCK " +
                "(DEPOT_ID, ITEM_ID, QNTY, BQTY, DEPOT_BL, REMARKS, IUSER, DATA_SOURCE, TOKEN) " +
                "VALUES ( '$storeCode','$itemCode',$goodQty,$badQty,$depotBalance,'','$userId','M','')"
        return executePost(sql)
    }

    suspend fun getReport(storeCode: String, dateDdMmYy: String, userId: String): List<ReportItem> {
        val sql = "SELECT D.ITEM_ID CODE, IM.ITEM_NAME NAME, SUM(D.QNTY) QNTY, " +
                "SUM(D.QNTY*IM.DIST_SALE_PRICE) DP_AMNT, SUM(D.QNTY*IM.ITEM_MRP) MRP_AMNT, " +
                "SUM(D.BQTY) BQTY, SUM(D.BQTY*IM.DIST_SALE_PRICE) DP_AMNT1, " +
                "SUM(D.BQTY*IM.ITEM_MRP) MRP_AMNT1 " +
                "FROM PPL.DAY_STOCK D INNER JOIN PPL.ITEM_MASTER IM ON D.ITEM_ID=IM.ITEM_ID " +
                "WHERE D.DEPOT_ID='$storeCode' " +
                "AND TRUNC(D.ENTRY_DATE)=TO_DATE('$dateDdMmYy','DD-MM-YY') " +
                "AND D.IUSER ='$userId' " +
                "GROUP BY D.ITEM_ID, IM.ITEM_NAME ORDER BY D.ITEM_ID ASC"
        return queryTableList(sql, Array<ReportItem>::class.java)
    }
}
