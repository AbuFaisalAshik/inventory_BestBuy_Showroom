package com.prg.inventorypro.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.prg.inventorypro.model.Item

@Dao
interface ItemDao {
    @Query("SELECT * FROM Item WHERE sId = :storeId")
    suspend fun getAllItems(storeId: String): List<Item>

    @Query("SELECT * FROM Item WHERE sId = :storeId AND (id = :query OR barCode = :query) LIMIT 1")
    suspend fun findExactItem(storeId: String, query: String): Item?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllItems(items: List<Item>)

    @Query("DELETE FROM Item")
    suspend fun deleteAllItems()
}
