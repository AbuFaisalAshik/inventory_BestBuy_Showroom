package com.prg.inventorypro.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.room.withTransaction
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.prg.inventorypro.R
import com.prg.inventorypro.api.PrgApiClient
import com.prg.inventorypro.databinding.ActivityDashboardBinding
import com.prg.inventorypro.databinding.ItemProductCardBinding
import com.prg.inventorypro.db.AppDatabase
import com.prg.inventorypro.model.Item
import com.prg.inventorypro.model.Promotion
import com.prg.inventorypro.model.StorePromoEntry
import com.prg.inventorypro.utils.Constants
import com.prg.inventorypro.utils.PriceCalculator
import com.prg.inventorypro.utils.PromoSnapshotManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class DashboardActivity : AppCompatActivity() {

    private data class IndexedItem(
        val item: Item,
        val searchKey: String
    )

    data class ProductRow(
        val item: Item,
        val badge: String?
    )

    private lateinit var binding: ActivityDashboardBinding
    private lateinit var db: AppDatabase
    private lateinit var adapter: ProductAdapter
    private lateinit var snapshotManager: PromoSnapshotManager

    private var indexedItems: List<IndexedItem> = emptyList()
    private var itemById: Map<String, Item> = emptyMap()
    private var itemByBarcode: Map<String, Item> = emptyMap()

    private var currentTab: String = "ALL"
    private var storeCode: String = ""
    private var storeName: String = ""
    private var userId: String = ""
    private var filterJob: Job? = null
    private var syncJob: Job? = null

    private companion object {
        const val AUTO_SYNC_INTERVAL_MS = 5 * 60 * 1000L
    }

    private val barcodeLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            val scanned = result.contents.trim()
            binding.etSearchCode.setText(scanned)
            openInstantProductByQuery(scanned)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
        storeCode = prefs.getString(Constants.KEY_STORE_CODE, "").orEmpty()
        storeName = prefs.getString(Constants.KEY_STORE_NAME, "Store").orEmpty()
        userId = prefs.getString(Constants.KEY_USER_CODE, "").orEmpty()

        binding.tvStoreTitle.text = storeName
        db = AppDatabase.getDatabase(this)
        snapshotManager = PromoSnapshotManager(this, storeCode)

        adapter = ProductAdapter { item ->
            openInstantSheet(item.id, item)
        }
        binding.rvItems.layoutManager = LinearLayoutManager(this)
        binding.rvItems.setHasFixedSize(true)
        binding.rvItems.setItemViewCacheSize(24)
        binding.rvItems.adapter = adapter

        // ওপরের হেডারে Sync-এর পাশে Report বাটন
        binding.btnReport.setOnClickListener {
            startActivity(Intent(this, ReportActivity::class.java))
        }

        binding.btnSync.setOnClickListener {
            PrgApiClient.clearItemCaches()
            syncFromServer(showToast = true)
        }

        // নিচের ৩-বাটনের ফিক্সড নেভিগেশন বার: সব পণ্য | বারকোড | আজকের অফার
        binding.navAllItems.setOnClickListener {
            if (currentTab != "ALL") {
                currentTab = "ALL"
                highlightNavTab("ALL")
                scheduleFilter(immediate = true)
            }
        }

        binding.navScanCenter.setOnClickListener {
            launchBarcodeScanner()
        }

        binding.navTodayOffers.setOnClickListener {
            if (currentTab != "OFFERS") {
                currentTab = "OFFERS"
                highlightNavTab("OFFERS")
                scheduleFilter(immediate = true)
            }
        }

        binding.btnQuickCheck.setOnClickListener {
            val q = binding.etSearchCode.text?.toString()?.trim().orEmpty()
            if (q.isNotEmpty()) openInstantProductByQuery(q)
        }

        binding.etSearchCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = binding.etSearchCode.text?.toString()?.trim().orEmpty()
                if (q.isNotEmpty()) openInstantProductByQuery(q)
                true
            } else false
        }

        binding.etSearchCode.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                scheduleFilter(immediate = false)
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        highlightNavTab("ALL")
        loadLocalThenSync()
    }

    override fun onResume() {
        super.onResume()
        if (storeCode.isNotEmpty() && indexedItems.isEmpty() && syncJob?.isActive != true) {
            syncFromServer(showToast = false)
        }
    }

    private fun launchBarcodeScanner() {
        val options = ScanOptions().apply {
            setCaptureActivity(CustomScannerActivity::class.java)
            // শুধু প্রচলিত শোরুম বারকোড ফরম্যাট রাখলে প্রতি ফ্রেমে ২–৩ গুণ দ্রুত স্ক্যান হয়
            setDesiredBarcodeFormats(
                "EAN_13", "EAN_8", "UPC_A", "UPC_E",
                "CODE_128", "CODE_39", "CODE_93", "ITF", "QR_CODE"
            )
            setPrompt("বক্সের ভেতর যেকোনো জায়গায় বারকোড ধরুন")
            setBeepEnabled(true)
            setOrientationLocked(false)
        }
        barcodeLauncher.launch(options)
    }

    private fun highlightNavTab(tab: String) {
        val activeColor = ContextCompat.getColor(this, R.color.brand_red)
        val inactiveColor = Color.parseColor("#6B7280")

        binding.tvNavAll.setTextColor(if (tab == "ALL") activeColor else inactiveColor)
        binding.tvNavAll.setTypeface(null, if (tab == "ALL") Typeface.BOLD else Typeface.NORMAL)

        binding.tvNavOffers.setTextColor(if (tab == "OFFERS") activeColor else inactiveColor)
        binding.tvNavOffers.setTypeface(null, if (tab == "OFFERS") Typeface.BOLD else Typeface.NORMAL)
    }

    private suspend fun buildIndex(items: List<Item>) = withContext(Dispatchers.Default) {
        val indexed = ArrayList<IndexedItem>(items.size)
        val byId = HashMap<String, Item>(items.size)
        val byBarcode = HashMap<String, Item>(items.size)

        for (item in items) {
            val idKey = item.id.trim().lowercase(Locale.ROOT)
            val bcKey = item.barCode.trim().lowercase(Locale.ROOT)
            val nameKey = item.name.lowercase(Locale.ROOT)
            indexed.add(IndexedItem(item, "$idKey $bcKey $nameKey"))
            if (idKey.isNotEmpty()) byId[idKey] = item
            if (bcKey.isNotEmpty()) byBarcode[bcKey] = item
        }

        indexedItems = indexed
        itemById = byId
        itemByBarcode = byBarcode
    }

    private fun scheduleFilter(immediate: Boolean) {
        filterJob?.cancel()
        val query = binding.etSearchCode.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val tabSnapshot = currentTab

        filterJob = lifecycleScope.launch {
            if (!immediate && query.isNotEmpty()) {
                delay(100)
            }

            val offerIds = snapshotManager.getTodayOfferIds()
            val badgeMap = snapshotManager.getPromoBadgeMap()
            val source = indexedItems

            val rows = withContext(Dispatchers.Default) {
                val result = ArrayList<ProductRow>(if (tabSnapshot == "OFFERS") offerIds.size.coerceAtLeast(16) else source.size)
                for (entry in source) {
                    val item = entry.item
                    if (tabSnapshot == "OFFERS" && item.id !in offerIds) continue
                    if (query.isNotEmpty() && !entry.searchKey.contains(query)) continue
                    result.add(ProductRow(item, badgeMap[item.id]))
                }
                result
            }

            adapter.submitList(rows)
            binding.tvItemCount.text = when (tabSnapshot) {
                "OFFERS" -> "${rows.size} টি পণ্যে আজ ডিসকাউন্ট চালু আছে"
                else -> "${rows.size} items • আজকের অফার: ${offerIds.size}"
            }
        }
    }

    private fun openInstantProductByQuery(query: String) {
        val key = query.trim().lowercase(Locale.ROOT)
        // O(1) তাৎক্ষণিক Lookup
        val matched = itemByBarcode[key] ?: itemById[key]
        val targetCode = matched?.id ?: query
        openInstantSheet(targetCode, matched)
    }

    private fun openInstantSheet(itemCode: String, cachedItem: Item?) {
        val sheet = ProductInstantSheet(
            storeCode = storeCode,
            userId = userId,
            itemCode = itemCode,
            cachedItem = cachedItem
        )
        sheet.show(supportFragmentManager, "ProductInstantSheet")
    }

    private fun loadLocalThenSync() {
        lifecycleScope.launch {
            val localItems = withContext(Dispatchers.IO) {
                // Warm up snapshot prefs off the main thread
                snapshotManager.getTodayOfferIds()
                snapshotManager.getPromoBadgeMap()
                db.itemDao().getAllItems(storeCode)
            }

            if (localItems.isNotEmpty()) {
                buildIndex(localItems)
                scheduleFilter(immediate = true)
            }

            val lastSyncMs = snapshotManager.getLastSyncTimeMs()
            val isStale = (System.currentTimeMillis() - lastSyncMs) > AUTO_SYNC_INTERVAL_MS
            if (localItems.isEmpty() || isStale) {
                syncFromServer(showToast = localItems.isEmpty())
            } else {
                // প্রোডাক্ট আগে থেকেই ফ্রেশ থাকলে শুধু ব্যাকগ্রাউন্ডে বাল্ক অফার মেমরিতে লোড রাখো (০ms শিট খোলার জন্য)
                refreshBulkPromotionsOnly()
            }
        }
    }

    private fun syncFromServer(showToast: Boolean) {
        if (syncJob?.isActive == true) return
        if (indexedItems.isEmpty()) {
            binding.pbItems.visibility = View.VISIBLE
        }
        syncJob = lifecycleScope.launch {
            try {
                // প্রোডাক্ট লিস্ট এবং শোরুমের সব ডিসকাউন্ট একসাথে (Parallel) আনা হচ্ছে
                val itemsDeferred = async { PrgApiClient.getStoreItems(storeCode) }
                val promosDeferred = async {
                    runCatching { PrgApiClient.getStorePromotionsBulk(storeCode) }.getOrNull()
                }

                val remoteItems = itemsDeferred.await()
                val bulkEntries = promosDeferred.await()

                if (bulkEntries != null) {
                    applyBulkPromoSnapshot(bulkEntries)
                }

                if (remoteItems.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        db.withTransaction {
                            db.itemDao().deleteAllItems()
                            db.itemDao().insertAllItems(remoteItems)
                        }
                    }
                    buildIndex(remoteItems)
                    scheduleFilter(immediate = true)
                    if (showToast) {
                        Toast.makeText(
                            this@DashboardActivity,
                            "Synced ${remoteItems.size} items",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                if (showToast) {
                    Toast.makeText(this@DashboardActivity, "Sync failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                binding.pbItems.visibility = View.GONE
            }
        }
    }

    private fun refreshBulkPromotionsOnly() {
        lifecycleScope.launch {
            val bulkEntries = runCatching {
                PrgApiClient.getStorePromotionsBulk(storeCode)
            }.getOrNull() ?: return@launch
            applyBulkPromoSnapshot(bulkEntries)
            scheduleFilter(immediate = true)
        }
    }

    private suspend fun applyBulkPromoSnapshot(bulkEntries: List<StorePromoEntry>) =
        withContext(Dispatchers.Default) {
            val activeOfferIds = HashSet<String>()
            val endingTodayIds = HashSet<String>()
            val yesterdayEndedIds = HashSet<String>()
            val badgeMap = HashMap<String, String>()
            val groupedActivePromos = HashMap<String, MutableList<Promotion>>()

            for (entry in bulkEntries) {
                val id = entry.itemId.trim()
                if (id.isEmpty()) continue

                val status = entry.status?.uppercase(Locale.US)
                val dPer = entry.discountPercent?.toDoubleOrNull() ?: 0.0
                val dTk = entry.discountTk?.toDoubleOrNull() ?: 0.0
                val hasFree = !entry.freeItem.isNullOrBlank() && entry.freeItem != "null"
                val hasOffer = dPer > 0.0 || dTk > 0.0 || hasFree

                if (status == "ACTIVE" || status == "ENDING_TODAY") {
                    groupedActivePromos.getOrPut(id) { ArrayList() }.add(entry.toPromotion())
                }

                if (!hasOffer) continue

                val badge = when {
                    dPer > 0.0 -> "${PriceCalculator.formatNumber(dPer)}% OFF"
                    dTk > 0.0 -> "৳${PriceCalculator.formatNumber(dTk)} OFF"
                    else -> "FREE OFFER"
                }

                when (status) {
                    "YESTERDAY_ENDED" -> yesterdayEndedIds.add(id)
                    "ENDING_TODAY" -> {
                        activeOfferIds.add(id)
                        endingTodayIds.add(id)
                        badgeMap[id] = badge
                    }
                    "ACTIVE" -> {
                        activeOfferIds.add(id)
                        badgeMap[id] = badge
                    }
                }
            }

            PrgApiClient.primeBulkPromotions(storeCode, groupedActivePromos)
            snapshotManager.saveTodaySnapshot(
                activeDiscountItemIds = activeOfferIds,
                endingTodayItemIds = endingTodayIds,
                yesterdayEndedItemIds = yesterdayEndedIds,
                promoBadges = badgeMap
            )
        }

    override fun onDestroy() {
        filterJob?.cancel()
        syncJob?.cancel()
        super.onDestroy()
    }

    class ProductAdapter(private val onClick: (Item) -> Unit) :
        ListAdapter<ProductRow, ProductAdapter.VH>(DIFF_CALLBACK) {

        companion object {
            private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ProductRow>() {
                override fun areItemsTheSame(oldItem: ProductRow, newItem: ProductRow): Boolean =
                    oldItem.item.id == newItem.item.id

                override fun areContentsTheSame(oldItem: ProductRow, newItem: ProductRow): Boolean =
                    oldItem == newItem
            }
        }

        inner class VH(val b: ItemProductCardBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(ItemProductCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = getItem(position)
            val item = row.item
            val ctx = holder.b.root.context
            holder.b.tvItemName.text = item.name
            holder.b.tvItemCode.text = "Code: ${item.id}  |  BC: ${item.barCode}"
            holder.b.tvItemStock.text = "Stock: ${item.stock}"
            holder.b.tvItemMrp.text = "৳${item.mrp}"

            val tagView = holder.b.tvItemPromoTag
            val badge = row.badge
            if (badge != null) {
                tagView.visibility = View.VISIBLE
                tagView.text = badge
                tagView.setBackgroundResource(R.drawable.bg_badge_green)
                tagView.setTextColor(ContextCompat.getColor(ctx, R.color.stock_green))
            } else {
                tagView.visibility = View.GONE
            }

            holder.b.root.setOnClickListener { onClick(item) }
        }
    }
}
