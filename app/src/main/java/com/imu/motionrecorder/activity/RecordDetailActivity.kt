package com.imu.motionrecorder.activity

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.imu.motionrecorder.App
import com.imu.motionrecorder.databinding.ActivityRecordDetailBinding
import com.imu.motionrecorder.util.DateUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.imu.motionrecorder.R

class RecordDetailActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRecordDetailBinding
    private val motionDatabase by lazy { (application as App).motionDatabase }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecordDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 获取记录ID
        val recordId = intent.getLongExtra("RECORD_ID", -1)
        if (recordId == -1L) {
            Toast.makeText(this, R.string.invalid_record, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // 加载记录详情
        loadRecordDetail(recordId)

        // 返回按钮
        binding.btnBack.setOnClickListener { finish() }
    }

    private fun loadRecordDetail(recordId: Long) {
        CoroutineScope(Dispatchers.IO).launch {
            val record = motionDatabase.motionRecordDao().getRecordById(recordId)
            withContext(Dispatchers.Main) {
                record?.let {
                    binding.tvStartTime.text = DateUtil.formatTimestamp(it.startTime)
                    binding.tvEndTime.text = DateUtil.formatTimestamp(it.endTime)
                    binding.tvDuration.text = DateUtil.formatDuration(it.duration)
                    binding.tvTotalDistance.text = String.format("%.2f m", it.totalDistance)
                    binding.tvMaxSpeed.text = String.format("%.2f m/s", it.maxSpeed)
                    binding.tvAvgSpeed.text = String.format("%.2f m/s", it.avgSpeed)
                    binding.tvMaxAcceleration.text = String.format("%.2f m/s²", it.maxAcceleration)
                    binding.tvMaxPitch.text = String.format("%.1f°", it.maxPitch)
                    binding.tvMaxRoll.text = String.format("%.1f°", it.maxRoll)
                    binding.tvMaxHeight.text = String.format("%.2f m", it.maxHeight)
                } ?: run {
                    Toast.makeText(this@RecordDetailActivity, R.string.record_not_found, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}