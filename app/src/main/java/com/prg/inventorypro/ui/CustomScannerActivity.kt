package com.prg.inventorypro.ui

import android.os.Bundle
import android.view.KeyEvent
import androidx.appcompat.app.AppCompatActivity
import com.google.zxing.client.android.Intents
import com.journeyapps.barcodescanner.CaptureManager
import com.journeyapps.barcodescanner.Size
import com.prg.inventorypro.databinding.ActivityCustomScannerBinding

class CustomScannerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCustomScannerBinding
    private lateinit var capture: CaptureManager
    private var torchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCustomScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        intent.putExtra(Intents.Scan.ORIENTATION_LOCKED, false)

        val metrics = resources.displayMetrics
        val minSide = minOf(metrics.widthPixels, metrics.heightPixels)
        val squareSize = (minSide * 0.86f).toInt().coerceAtLeast(480)
        binding.barcodeScanner.barcodeView.framingRectSize = Size(squareSize, squareSize)
        binding.barcodeScanner.barcodeView.cameraSettings.isAutoFocusEnabled = true

        binding.barcodeScanner.viewFinder.setLaserVisibility(false)
        binding.barcodeScanner.setStatusText("বক্সের ভেতর যেকোনো জায়গায় বারকোড ধরুন")

        binding.btnScannerClose.setOnClickListener { finish() }

        binding.btnScannerTorch.setOnClickListener {
            torchOn = !torchOn
            if (torchOn) {
                binding.barcodeScanner.setTorchOn()
                binding.btnScannerTorch.text = "🔦 বন্ধ করুন"
            } else {
                binding.barcodeScanner.setTorchOff()
                binding.btnScannerTorch.text = "🔦 ফ্ল্যাশ"
            }
        }

        capture = CaptureManager(this, binding.barcodeScanner)
        capture.initializeFromIntent(intent, savedInstanceState)
        capture.decode()
    }

    override fun onResume() {
        super.onResume()
        capture.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        capture.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        capture.onSaveInstanceState(outState)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        capture.onRequestPermissionsResult(requestCode, permissions.map { it }.toTypedArray(), grantResults)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val handled = event != null && binding.barcodeScanner.onKeyDown(keyCode, event)
        return handled || super.onKeyDown(keyCode, event)
    }
}
