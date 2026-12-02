package com.prg.inventorypro.ui

import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.prg.inventorypro.R
import com.prg.inventorypro.api.PrgApiClient
import com.prg.inventorypro.databinding.SheetInstantProductBinding
import com.prg.inventorypro.model.Item
import com.prg.inventorypro.model.Promotion
import com.prg.inventorypro.utils.DiscountSummary
import com.prg.inventorypro.utils.PriceCalculator
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

class ProductInstantSheet(
    private val storeCode: String,
    private val userId: String,
    private val itemCode: String,
    private val cachedItem: Item? = null
) : BottomSheetDialogFragment() {

    private var _binding: SheetInstantProductBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = SheetInstantProductBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ১) 0ms Instant Render: মেমরি ক্যাশ থেকে সাথে সাথেই দাম, ডিসকাউন্ট ও অফার দেখানো
        val cachedDetail = PrgApiClient.getCachedItemDetail(storeCode, itemCode)
        val cachedPromos = PrgApiClient.getCachedPromotions(storeCode, itemCode)

        val initName = cachedDetail?.name?.takeIf { it.isNotBlank() } ?: cachedItem?.name
        val initBarcode = cachedDetail?.barCode?.takeIf { it.isNotBlank() } ?: cachedItem?.barCode ?: "-"
        val initVendor = cachedDetail?.vendor?.takeIf { it.isNotBlank() }
        val initStock = cachedDetail?.stock?.takeIf { it.isNotBlank() } ?: cachedItem?.stock ?: "0"
        val initMrp = cachedDetail?.mrp?.takeIf { it.isNotBlank() } ?: cachedItem?.mrp ?: "0"

        if (initName != null) {
            binding.tvSheetName.text = initName
            binding.tvSheetMeta.text = if (initVendor != null) {
                "Code: $itemCode  •  Barcode: $initBarcode\nVendor: $initVendor"
            } else {
                "Code: $itemCode  •  Barcode: $initBarcode"
            }
            updateStockBadge(initStock)

            if (cachedPromos != null) {
                val summary = PriceCalculator.calculateBestDiscount(initMrp, cachedPromos)
                renderPriceSummary(summary)
                renderPromotionsList(cachedPromos)
            } else {
                binding.tvOriginalMrp.text = "MRP: ৳$initMrp"
                binding.tvFinalPrice.text = "Final Price: ৳$initMrp"
                binding.tvFinalPrice.setTextColor(ContextCompat.getColor(requireContext(), R.color.stock_green))
            }
        }

        // ২) ফ্রেশ ডিটেইল ও প্রমোশন ক্যাশে থাকলে আর নেটওয়ার্ক কল ছাড়াই সাথে সাথেই রেডি!
        if (cachedDetail != null && cachedPromos != null) {
            binding.pbSheetLoading.visibility = View.GONE
            return
        }

        // ৩) নাহলে ব্যাকগ্রাউন্ডে দ্রুত লাইভ স্টক, ভেন্ডর ও অফার আপডেট করা
        val alreadyRenderedInstant = initName != null && cachedPromos != null
        fetchLiveDetailsAndPromotions(showSpinner = !alreadyRenderedInstant, hasCachedPromos = cachedPromos != null)
    }

    private fun fetchLiveDetailsAndPromotions(showSpinner: Boolean, hasCachedPromos: Boolean) {
        binding.pbSheetLoading.visibility = if (showSpinner) View.VISIBLE else View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val detailDeferred = async { runCatching { PrgApiClient.getItemDetail(storeCode, itemCode) }.getOrNull() }
                val promoDeferred = if (hasCachedPromos) {
                    null
                } else {
                    async { runCatching { PrgApiClient.getItemPromotions(storeCode, itemCode) }.getOrDefault(emptyList()) }
                }

                val detail = detailDeferred.await()
                val promotions = promoDeferred?.await() ?: PrgApiClient.getCachedPromotions(storeCode, itemCode).orEmpty()

                if (_binding == null || !isAdded) return@launch

                val name = detail?.name?.takeIf { it.isNotBlank() } ?: cachedItem?.name ?: "Item #$itemCode"
                val barcode = detail?.barCode?.takeIf { it.isNotBlank() } ?: cachedItem?.barCode ?: "-"
                val vendor = detail?.vendor?.takeIf { it.isNotBlank() } ?: "-"
                val stock = detail?.stock?.takeIf { it.isNotBlank() } ?: cachedItem?.stock ?: "0"
                val mrp = detail?.mrp?.takeIf { it.isNotBlank() } ?: cachedItem?.mrp ?: "0"

                binding.tvSheetName.text = name
                binding.tvSheetMeta.text = "Code: $itemCode  •  Barcode: $barcode\nVendor: $vendor"
                updateStockBadge(stock)

                val summary = PriceCalculator.calculateBestDiscount(mrp, promotions)
                renderPriceSummary(summary)
                renderPromotionsList(promotions)

            } catch (e: Exception) {
                if (isAdded && showSpinner) {
                    Toast.makeText(requireContext(), "Error loading live data: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (_binding != null) {
                    binding.pbSheetLoading.visibility = View.GONE
                }
            }
        }
    }

    private fun updateStockBadge(stockStr: String) {
        val stockVal = stockStr.toDoubleOrNull() ?: 0.0
        binding.tvSheetStockBadge.text = "Stock: $stockStr pcs"
        if (stockVal > 0) {
            binding.tvSheetStockBadge.setBackgroundResource(R.drawable.bg_badge_green)
            binding.tvSheetStockBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.stock_green))
        } else {
            binding.tvSheetStockBadge.setBackgroundResource(R.drawable.bg_badge_red)
            binding.tvSheetStockBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.brand_red))
        }
    }

    private fun renderPriceSummary(summary: DiscountSummary) {
        val mrpFormatted = PriceCalculator.formatNumber(summary.originalMrp)
        val finalFormatted = PriceCalculator.formatNumber(summary.finalPrice)

        binding.tvDiscountBadge.text = summary.badgeText
        binding.tvFinalPrice.text = "Final Price: ৳$finalFormatted"
        binding.tvFinalPrice.setTextColor(ContextCompat.getColor(requireContext(), R.color.stock_green))

        if (summary.hasDiscount) {
            binding.tvOriginalMrp.text = "Was ৳$mrpFormatted "
            binding.tvOriginalMrp.setTextColor(Color.parseColor("#6B7280"))
            binding.tvOriginalMrp.paintFlags = binding.tvOriginalMrp.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG

            binding.tvSavingsNote.visibility = View.VISIBLE
            binding.tvSavingsNote.text = "Save ৳${PriceCalculator.formatNumber(summary.discountAmount)} (${PriceCalculator.formatNumber(summary.discountPercent)}%)"
            binding.tvSavingsNote.setTextColor(ContextCompat.getColor(requireContext(), R.color.stock_green))
        } else {
            binding.tvOriginalMrp.text = "MRP: ৳$mrpFormatted"
            binding.tvOriginalMrp.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            binding.tvOriginalMrp.paintFlags = binding.tvOriginalMrp.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

            binding.tvSavingsNote.visibility = View.GONE
        }
    }

    private fun renderPromotionsList(promotions: List<Promotion>) {
        binding.llPromoList.removeAllViews()
        if (promotions.isEmpty()) {
            val emptyTv = TextView(requireContext()).apply {
                text = "No active promotion for this item."
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
                textSize = 15f
                setPadding(0, 6, 0, 6)
            }
            binding.llPromoList.addView(emptyTv)
            return
        }

        for (p in promotions) {
            val tv = TextView(requireContext()).apply {
                val pct = p.discountPercent?.takeIf { it != "0" && it.isNotBlank() }?.let { "$it% OFF" } ?: ""
                val tk = p.discountTk?.takeIf { it != "0" && it.isNotBlank() }?.let { "৳$it OFF" } ?: ""
                val free = p.freeItem?.takeIf { it.isNotBlank() && it != "null" }?.let { " | Free: $it" } ?: ""
                val offer = listOf(pct, tk).filter { it.isNotBlank() }.joinToString(" / ")
                text = "• ${p.name ?: "Offer"} ($offer$free)\n   Valid: ${p.fromDate ?: ""} to ${p.toDate ?: ""} (${p.paymentType ?: ""})"
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
                textSize = 15f
                setLineSpacing(4f, 1.1f)
                setPadding(0, 8, 0, 8)
            }
            binding.llPromoList.addView(tv)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
