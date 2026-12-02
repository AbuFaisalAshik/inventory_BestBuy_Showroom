package com.prg.inventorypro.ui

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.prg.inventorypro.api.PrgApiClient
import com.prg.inventorypro.databinding.ActivityReportBinding
import com.prg.inventorypro.model.ReportItem
import com.prg.inventorypro.utils.Constants
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class ReportActivity : AppCompatActivity() {
    private lateinit var binding: ActivityReportBinding
    private val cal = Calendar.getInstance()
    private val sdf = SimpleDateFormat("dd-MM-yy", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.rvReport.layoutManager = LinearLayoutManager(this)
        binding.btnPickDate.text = sdf.format(cal.time)
        binding.btnPickDate.setOnClickListener {
            DatePickerDialog(
                this,
                { _, y, m, d ->
                    cal.set(y, m, d)
                    val dateStr = sdf.format(cal.time)
                    binding.btnPickDate.text = dateStr
                    loadReport(dateStr)
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        loadReport(sdf.format(cal.time))
    }

    private fun loadReport(dateStr: String) {
        val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
        val storeCode = prefs.getString(Constants.KEY_STORE_CODE, "").orEmpty()
        val userId = prefs.getString(Constants.KEY_USER_CODE, "").orEmpty()

        binding.pbReport.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val list = PrgApiClient.getReport(storeCode, dateStr, userId)
                binding.rvReport.adapter = SimpleReportAdapter(list)
                if (list.isEmpty()) {
                    Toast.makeText(this@ReportActivity, "No report found for $dateStr", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@ReportActivity, "Report error: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.pbReport.visibility = View.GONE
            }
        }
    }

    class SimpleReportAdapter(private val list: List<ReportItem>) :
        RecyclerView.Adapter<SimpleReportAdapter.VH>() {
        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                setPadding(24, 20, 24, 20)
                textSize = 14f
            }
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = list[position]
            holder.tv.text = "${r.name} (${r.code})\nGood: ${r.goodQty} (MRP: ৳${r.mrpAmnt})  |  Bad: ${r.badQty}"
        }

        override fun getItemCount() = list.size
    }
}
