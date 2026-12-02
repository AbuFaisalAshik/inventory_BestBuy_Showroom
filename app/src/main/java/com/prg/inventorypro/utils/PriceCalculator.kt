package com.prg.inventorypro.utils

import com.prg.inventorypro.model.Promotion
import kotlin.math.max

data class DiscountSummary(
    val originalMrp: Double,
    val discountPercent: Double,
    val discountAmount: Double,
    val finalPrice: Double,
    val hasDiscount: Boolean,
    val badgeText: String,
    val bestPromotion: Promotion?
)

object PriceCalculator {
    fun calculateBestDiscount(mrpStr: String?, promotions: List<Promotion>): DiscountSummary {
        val mrp = mrpStr?.toDoubleOrNull() ?: 0.0
        if (mrp <= 0.0 || promotions.isEmpty()) {
            return DiscountSummary(
                originalMrp = mrp,
                discountPercent = 0.0,
                discountAmount = 0.0,
                finalPrice = mrp,
                hasDiscount = false,
                badgeText = "No Discount",
                bestPromotion = null
            )
        }

        var bestFinal = mrp
        var bestPct = 0.0
        var bestAmt = 0.0
        var bestPromo: Promotion? = null

        for (promo in promotions) {
            val dPer = promo.discountPercent?.toDoubleOrNull() ?: 0.0
            val dTk = promo.discountTk?.toDoubleOrNull() ?: 0.0

            val candidateDiscount = when {
                dPer > 0.0 -> mrp * (dPer / 100.0)
                dTk > 0.0 -> dTk
                else -> 0.0
            }
            val candidateFinal = max(0.0, mrp - candidateDiscount)
            if (candidateDiscount > 0.0 && candidateFinal < bestFinal) {
                bestFinal = candidateFinal
                bestAmt = candidateDiscount
                bestPct = if (dPer > 0.0) dPer else (candidateDiscount / mrp) * 100.0
                bestPromo = promo
            }
        }

        val hasDisc = bestAmt > 0.0
        val badge = when {
            !hasDisc -> "Promo Available"
            (bestPromo?.discountPercent?.toDoubleOrNull() ?: 0.0) > 0.0 ->
                "${formatNumber(bestPct)}% OFF"
            else ->
                "৳${formatNumber(bestAmt)} OFF (${formatNumber(bestPct)}%)"
        }

        return DiscountSummary(
            originalMrp = mrp,
            discountPercent = bestPct,
            discountAmount = bestAmt,
            finalPrice = bestFinal,
            hasDiscount = hasDisc,
            badgeText = badge,
            bestPromotion = bestPromo
        )
    }

    fun formatNumber(value: Double): String {
        return if (value % 1.0 == 0.0) {
            String.format("%.0f", value)
        } else {
            String.format("%.2f", value)
        }
    }
}
