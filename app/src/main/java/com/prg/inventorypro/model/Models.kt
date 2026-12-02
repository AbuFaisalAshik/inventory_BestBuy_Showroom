package com.prg.inventorypro.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.gson.annotations.SerializedName

data class User(
    @SerializedName("ID") val id: String = "",
    @SerializedName("NAME") val name: String = "",
    @SerializedName("CODE") val code: String = ""
)

data class Store(
    @SerializedName("CODE") val id: String = "",
    @SerializedName("NAME") val name: String = "",
    @SerializedName("ADDRESS") val address: String = ""
)

@Entity(tableName = "Item")
data class Item(
    @SerializedName("STORE_CODE") val sId: String = "",
    @PrimaryKey
    @SerializedName("CODE") val id: String = "",
    @SerializedName("NAME") val name: String = "",
    @SerializedName("BAR_CODE") val barCode: String = "",
    @SerializedName("DEPOT_BL") val stock: String = "0",
    @SerializedName("ITEM_MRP") val mrp: String = "0"
)

data class ItemDetail(
    @SerializedName("CODE") val code: String = "",
    @SerializedName("NAME") val name: String = "",
    @SerializedName("BAR_CODE") val barCode: String? = "",
    @SerializedName("MRP") val mrp: String? = "0",
    @SerializedName("STOCK") val stock: String? = "0",
    @SerializedName("VENDOR") val vendor: String? = ""
)

data class Promotion(
    @SerializedName("PROGRAMM_NAME") val name: String? = "",
    @SerializedName("F_QTY") val fromQty: String? = "",
    @SerializedName("T_QTY") val toQty: String? = "",
    @SerializedName("D_PER") val discountPercent: String? = "0",
    @SerializedName("D_TK") val discountTk: String? = "0",
    @SerializedName("F_DATE") val fromDate: String? = "",
    @SerializedName("T_DATE") val toDate: String? = "",
    @SerializedName("FREE_ITEM") val freeItem: String? = "",
    @SerializedName("P_TYPE") val paymentType: String? = ""
)

data class StorePromoEntry(
    @SerializedName("ITEM_ID") val itemId: String = "",
    @SerializedName("PROGRAMM_NAME") val name: String? = "",
    @SerializedName("F_QTY") val fromQty: String? = "",
    @SerializedName("T_QTY") val toQty: String? = "",
    @SerializedName("D_PER") val discountPercent: String? = "0",
    @SerializedName("D_TK") val discountTk: String? = "0",
    @SerializedName("F_DATE") val fromDate: String? = "",
    @SerializedName("T_DATE") val toDate: String? = "",
    @SerializedName("FREE_ITEM") val freeItem: String? = "",
    @SerializedName("P_TYPE") val paymentType: String? = "",
    @SerializedName("STATUS") val status: String? = "ACTIVE"
) {
    fun toPromotion(): Promotion = Promotion(
        name = name,
        fromQty = fromQty,
        toQty = toQty,
        discountPercent = discountPercent,
        discountTk = discountTk,
        fromDate = fromDate,
        toDate = toDate,
        freeItem = freeItem,
        paymentType = paymentType
    )
}

data class ReportItem(
    @SerializedName("CODE") val code: String = "",
    @SerializedName("NAME") val name: String = "",
    @SerializedName("QNTY") val goodQty: String = "0",
    @SerializedName("DP_AMNT") val dpAmnt: String = "0",
    @SerializedName("MRP_AMNT") val mrpAmnt: String = "0",
    @SerializedName("BQTY") val badQty: String = "0",
    @SerializedName("DP_AMNT1") val dpAmnt1: String = "0",
    @SerializedName("MRP_AMNT1") val mrpAmnt1: String = "0"
)
