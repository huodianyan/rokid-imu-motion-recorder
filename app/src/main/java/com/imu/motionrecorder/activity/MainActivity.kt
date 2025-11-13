package com.imu.motionrecorder.activity

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.imu.motionrecorder.App
import com.imu.motionrecorder.database.MotionRecord
import com.imu.motionrecorder.sensor.IMUSensorManager
import com.imu.motionrecorder.sensor.IMUTracker
import com.imu.motionrecorder.util.DateUtil
import com.imu.motionrecorder.util.PermissionUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.imu.motionrecorder.R
import android.util.Log

class MainActivity : AppCompatActivity() {
    // UI组件
    private lateinit var tvStatus: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvAcceleration: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvAttitude: TextView
    private lateinit var tvHeight: TextView
    private lateinit var tvDuration: TextView
    // 【修改1】: 替换旧按钮为新的 Toggle 按钮
    private lateinit var btnToggleRecord: MaterialButton
    private lateinit var btnHistory: MaterialButton
    private lateinit var btnExit: MaterialButton

    // 核心对象
    private lateinit var imuSensorManager: IMUSensorManager
    private lateinit var imuTracker: IMUTracker
    private val motionDatabase by lazy { (application as App).motionDatabase }

    // 状态变量
    private enum class RecordState { IDLE, RECORDING } // 【修改2】简化状态，去掉PAUSED
    private var currentState = RecordState.IDLE
    private var recordStartTime = 0L
    private var recordDuration = 0L
    private var timer: CountDownTimer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 初始化UI
        initView()

        // 检查权限
        checkAndRequestPermissions()

        // 绑定按钮事件
        bindEvents()
    }

    private fun initView() {
        tvStatus = findViewById(R.id.tv_status)
        tvSpeed = findViewById(R.id.tv_speed)
        tvAcceleration = findViewById(R.id.tv_acceleration)
        tvDistance = findViewById(R.id.tv_distance)
        tvAttitude = findViewById(R.id.tv_attitude)
        tvHeight = findViewById(R.id.tv_height)
        tvDuration = findViewById(R.id.tv_duration)
        // 【修改3】: 找到新的按钮ID
        btnToggleRecord = findViewById(R.id.btn_toggle_record)
        btnHistory = findViewById(R.id.btn_history)
        btnExit = findViewById(R.id.btn_exit)
    }

    private fun initIMU() {
        imuSensorManager = IMUSensorManager(this)
        imuTracker = IMUTracker()

        // 检查传感器可用性
        if (!imuSensorManager.isAccelerometerAvailable || !imuSensorManager.isGyroscopeAvailable) {
            Toast.makeText(this, R.string.sensor_not_supported, Toast.LENGTH_LONG).show()
            btnToggleRecord.isEnabled = false
            return
        }

        // 权限通过后，立即开始校准流程
        showCalibrationDialog()
    }

    private fun showCalibrationDialog() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("正在校准传感器")
            .setMessage("请尽量保持静止...\n(0/200)")
            .setCancelable(false)
            .create()

        dialog.show()

        imuTracker.startCalibration() // 重置校准状态

        imuSensorManager.startCalibrationListening { imuData ->
            // 在后台线程处理数据，避免阻塞UI
            val isDone = imuTracker.processCalibrationData(imuData)

            // 更新UI必须在主线程
            runOnUiThread {
                if (isDone) {
                    imuSensorManager.stopCalibrationListening()
                    dialog.dismiss()
                    Toast.makeText(this, "校准完成！", Toast.LENGTH_SHORT).show()
                } else {
                    // 更新进度
                    val progress = imuTracker.getCalibrationProgress()
                    dialog.setMessage("请尽量保持静止...\n($progress/200)")
                }
            }
        }
    }

    // 【修改4】: 重写按钮绑定逻辑
    private fun bindEvents() {
        // 开始/停止 切换按钮
        btnToggleRecord.setOnClickListener {
            if (currentState == RecordState.IDLE) {
                // 如果当前是空闲状态，则开始记录
                if (!imuTracker.isCalibrated) {
                    showCalibrationDialog() // 如果未校准，则重新校准
                } else {
                    startRecordingFlow()
                }
            } else {
                // 如果当前是记录状态，则停止记录
                stopRecordingFlow()
            }
        }

        // 查看历史记录
        btnHistory.setOnClickListener {
            // 在非录制状态下才允许查看历史
            if (currentState == RecordState.IDLE) {
                startActivity(Intent(this, RecordListActivity::class.java))
            }
        }
        btnExit.setOnClickListener {
            finish() // 关闭当前Activity，如果这是唯一的Activity，则退出App
        }
    }

    // 【修改5】: 整合开始记录的流程
    private fun startRecordingFlow() {
        currentState = RecordState.RECORDING
        recordStartTime = System.currentTimeMillis()
        imuTracker.reset()

        // 更新UI为“录制中”状态
        tvStatus.text = getString(R.string.recording)
        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.rgrcolor))
        btnToggleRecord.text = getString(R.string.stop)
//        btnToggleRecord.backgroundTintList = ContextCompat.getColorStateList(this, R.color.red)
        btnHistory.isEnabled = false

        // 启动传感器监听
        imuSensorManager.startListening { imuData ->
            imuTracker.update(imuData)
            runOnUiThread {
                updateRealTimeUI()
            }
        }

        // 启动时长计时器
        timer = object : CountDownTimer(Long.MAX_VALUE, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                recordDuration = System.currentTimeMillis() - recordStartTime
                tvDuration.text = DateUtil.formatDuration(recordDuration)
            }
            override fun onFinish() {}
        }.start()
    }

    // 【修改6】: 整合停止记录的流程
    private fun stopRecordingFlow() {
        currentState = RecordState.IDLE
        imuSensorManager.stopListening()
        timer?.cancel()

        saveRecord()

        // 更新UI为“准备”状态
        tvStatus.text = getString(R.string.ready_to_record)
        tvStatus.setTextColor(ContextCompat.getColor(this, R.color.rgrcolor_normal))
        btnToggleRecord.text = getString(R.string.start)
//        btnToggleRecord.backgroundTintList = ContextCompat.getColorStateList(this, R.color.green)
        btnHistory.isEnabled = true

        // 重置实时数据UI
        resetUI()
    }


    // 启动记录（传感器+计时器） -  这个旧函数可以删掉或不再使用
    // private fun startRecording() { ... }

    // 更新实时数据UI
    private fun updateRealTimeUI() {
        val currentSpeed = imuTracker.getCurrentSpeed()
        val currentAccel = kotlin.math.sqrt(
            imuTracker.linearAccelX * imuTracker.linearAccelX +
                    imuTracker.linearAccelY * imuTracker.linearAccelY +
                    imuTracker.linearAccelZ * imuTracker.linearAccelZ
        )
        val totalDistance = imuTracker.getTotalDistance()

//        tvSpeed.text = String.format("%.2f m/s", currentSpeed)
        tvSpeed.text = String.format("%.2f, %.2f, %.2f m/s", imuTracker.velocityX, imuTracker.velocityY, imuTracker.velocityZ)
//        tvAcceleration.text = String.format("%.2f m/s²", currentAccel)
        tvAcceleration.text = String.format("%.2f, %.2f, %.2f m/s²", imuTracker.linearAccelX, imuTracker.linearAccelY, imuTracker.linearAccelZ)
        tvDistance.text = String.format("%.2f m", totalDistance)
        tvAttitude.text = String.format("俯仰: %.1f° 横滚: %.1f° 偏航: %.1f°", imuTracker.pitch*180/ Math.PI, imuTracker.roll*180/ Math.PI, imuTracker.yaw*180/ Math.PI)
        tvHeight.text = String.format("%.2f m", imuTracker.height)
    }

    // 保存运动记录到数据库
    private fun saveRecord() {
        val totalDistance = imuTracker.getTotalDistance()
        val avgSpeed = if (recordDuration == 0L) 0f else totalDistance / (recordDuration / 1000f)

        val record = MotionRecord(
            startTime = recordStartTime,
            duration = recordDuration,
            totalDistance = totalDistance,
            maxSpeed = imuTracker.maxSpeed,
            avgSpeed = avgSpeed,
            maxAcceleration = imuTracker.maxLinearAccel,
            maxPitch = imuTracker.maxPitch,
            maxRoll = imuTracker.maxRoll,
            maxHeight = imuTracker.maxHeight
        )

        // 数据库操作（子线程）
        lifecycleScope.launch(Dispatchers.IO) {
            motionDatabase.motionRecordDao().insertRecord(record)
            withContext(Dispatchers.Main) {
                Toast.makeText(this@MainActivity, R.string.record_saved, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 重置UI显示
    private fun resetUI() {
        // 保留你原有的格式化，只在停止后清零
        tvSpeed.text = String.format("%.2f, %.2f, %.2f m/s", 0f, 0f, 0f)
        tvAcceleration.text = String.format("%.2f, %.2f, %.2f m/s²", 0f, 0f, 0f)
        tvDistance.text = "0.00 m"
        tvAttitude.text = "俯仰: 0.0° 横滚: 0.0° 偏航: 0.0°"
        tvHeight.text = "0.00 m"
        tvDuration.text = "00:00"
        recordDuration = 0L
    }

    private fun checkAndRequestPermissions() {
        when {
            PermissionUtil.hasAllPermissions(this) -> {
                initIMU()
            }
            ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.BODY_SENSORS) -> {
                showPermissionRationaleDialog()
            }
            else -> {
                PermissionUtil.requestPermissions(this)
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PermissionUtil.PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }){
                initIMU()
            } else {
                Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }
    private fun showPermissionRationaleDialog() {
        AlertDialog.Builder(this)
            .setTitle("需要传感器权限")
            .setMessage("本应用需要访问身体传感器来记录和分析运动数据。请授予此权限以启用核心功能。")
            .setPositiveButton("好的") { _, _ ->
                PermissionUtil.requestPermissions(this)
            }
            .setNegativeButton("取消", null)
            .show()
    }
    override fun onDestroy() {
        super.onDestroy()
        // 确保所有监听器都被注销
        if (::imuSensorManager.isInitialized) {
            imuSensorManager.stopCalibrationListening()
            imuSensorManager.stopListening()
        }
        timer?.cancel()
    }
}
