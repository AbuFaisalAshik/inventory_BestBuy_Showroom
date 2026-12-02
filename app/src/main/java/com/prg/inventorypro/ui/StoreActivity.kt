package com.prg.inventorypro.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.prg.inventorypro.api.PrgApiClient
import com.prg.inventorypro.databinding.ActivityStoreBinding
import com.prg.inventorypro.databinding.ItemStoreCardBinding
import com.prg.inventorypro.model.Store
import com.prg.inventorypro.utils.Constants
import kotlinx.coroutines.launch

class StoreActivity : AppCompatActivity() {
    private lateinit var binding: ActivityStoreBinding
    private var allStores: List<Store> = emptyList()
    private lateinit var adapter: StoreAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStoreBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.tvDeveloperInfo.text = "Modified by Md Abu Faisal • linktr.ee/abufaisalashik"
        binding.tvDeveloperInfo.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://linktr.ee/abufaisalashik"))
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "linktr.ee/abufaisalashik", Toast.LENGTH_SHORT).show()
            }
        }

        adapter = StoreAdapter { store ->
            val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            prefs.edit()
                .putString(Constants.KEY_STORE_CODE, store.id)
                .putString(Constants.KEY_STORE_NAME, store.name)
                .apply()
            startActivity(Intent(this, DashboardActivity::class.java))
        }

        binding.rvStore.layoutManager = LinearLayoutManager(this)
        binding.rvStore.adapter = adapter

        binding.etSearchStore.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                adapter.submit(allStores.filter {
                    it.name.lowercase().contains(q) || it.id.lowercase().contains(q)
                })
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        loadStores()
    }

    private fun loadStores() {
        val userId = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
            .getString(Constants.KEY_USER_CODE, "").orEmpty()
        binding.pbStore.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                allStores = PrgApiClient.getStores(userId)
                adapter.submit(allStores)
            } catch (e: Exception) {
                Toast.makeText(this@StoreActivity, "Could not load stores: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.pbStore.visibility = View.GONE
            }
        }
    }

    class StoreAdapter(private val onClick: (Store) -> Unit) :
        RecyclerView.Adapter<StoreAdapter.VH>() {
        private var list: List<Store> = emptyList()

        fun submit(newList: List<Store>) {
            list = newList
            notifyDataSetChanged()
        }

        inner class VH(val b: ItemStoreCardBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(ItemStoreCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = list[position]
            holder.b.tvStoreName.text = s.name
            holder.b.tvStoreCode.text = "Code: ${s.id}"
            holder.b.tvStoreAddress.text = s.address
            holder.b.root.setOnClickListener { onClick(s) }
        }

        override fun getItemCount() = list.size
    }
}
