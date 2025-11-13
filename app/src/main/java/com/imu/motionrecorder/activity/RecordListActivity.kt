package com.imu.motionrecorder.activity

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.imu.motionrecorder.App
import com.imu.motionrecorder.database.MotionRecord
import com.imu.motionrecorder.databinding.ActivityRecordListBinding
import com.imu.motionrecorder.databinding.ItemRecordBinding
import com.imu.motionrecorder.util.DateUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.imu.motionrecorder.R

class RecordListActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecordListBinding
    private val motionDatabase by lazy { (application as App).motionDatabase }
    private lateinit var recordAdapter: RecordAdapter
    private var recordList = mutableListOf<MotionRecord>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecordListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 初始化RecyclerView
        initRecyclerView()

        // 加载历史记录
        loadRecords()

        // 返回按钮
        binding.btnBack.setOnClickListener { finish() }

        // 清空所有记录
        binding.btnClearAll.setOnClickListener {
            clearAllRecords()
        }
    }

    private fun initRecyclerView() {
        recordAdapter = RecordAdapter(recordList) { recordId ->
            // 点击记录，跳转到详情页
            val intent = Intent(this, RecordDetailActivity::class.java)
            intent.putExtra("RECORD_ID", recordId)
            startActivity(intent)
        }
        binding.rvRecords.apply {
            layoutManager = LinearLayoutManager(this@RecordListActivity)
            adapter = recordAdapter
        }
    }

    // 加载所有历史记录
    private fun loadRecords() {
        CoroutineScope(Dispatchers.IO).launch {
            motionDatabase.motionRecordDao().getAllRecordsFlow().collect { records ->
                recordList.clear()
                recordList.addAll(records)
                withContext(Dispatchers.Main) {
                    recordAdapter.notifyDataSetChanged()
                    binding.tvEmptyHint.visibility = if (recordList.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    // 清空所有记录
    private fun clearAllRecords() {
        CoroutineScope(Dispatchers.IO).launch {
            motionDatabase.motionRecordDao().deleteAllRecords()
            withContext(Dispatchers.Main) {
                Toast.makeText(this@RecordListActivity, R.string.all_records_cleared, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 记录列表适配器
    inner class RecordAdapter(
        private val data: List<MotionRecord>,
        private val onItemClick: (Long) -> Unit
    ) : RecyclerView.Adapter<RecordAdapter.ViewHolder>() {

        inner class ViewHolder(private val binding: ItemRecordBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(record: MotionRecord) {
                binding.tvDate.text = DateUtil.formatTimestamp(record.startTime)
                binding.tvDuration.text = DateUtil.formatDuration(record.duration)
                binding.tvDistance.text = String.format("%.2f m", record.totalDistance)
                binding.tvMaxSpeed.text = String.format("%.2f m/s", record.maxSpeed)
                itemView.setOnClickListener { onItemClick(record.id) }
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemRecordBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(data[position])
        }

        override fun getItemCount() = data.size
    }
}