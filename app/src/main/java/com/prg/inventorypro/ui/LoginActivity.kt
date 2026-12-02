package com.prg.inventorypro.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.prg.inventorypro.api.PrgApiClient
import com.prg.inventorypro.databinding.ActivityLoginBinding
import com.prg.inventorypro.utils.Constants
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
        val savedUserId = prefs.getString(Constants.KEY_USER_CODE, "").orEmpty()
        val savedUserName = prefs.getString(Constants.KEY_USER_NAME, "").orEmpty()
        val savedStoreCode = prefs.getString(Constants.KEY_STORE_CODE, "").orEmpty()

        if (savedUserId.isNotEmpty() && savedUserName.isNotEmpty()) {
            if (savedStoreCode.isNotEmpty()) {
                startActivity(Intent(this, DashboardActivity::class.java))
            } else {
                startActivity(Intent(this, StoreActivity::class.java))
            }
            finish()
            return
        }

        if (savedUserId.isNotEmpty()) {
            binding.etUserId.setText(savedUserId)
        }
        binding.cbRemember.isChecked = true

        binding.tvDeveloperInfo.text = "Modified by Md Abu Faisal • linktr.ee/abufaisalashik"
        binding.tvDeveloperInfo.setOnClickListener {
            openLinktree()
        }

        binding.btnSignIn.setOnClickListener {
            val userId = binding.etUserId.text?.toString()?.trim().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()

            if (userId.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Enter User ID and Password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            performLogin(userId, password)
        }
    }

    private fun openLinktree() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://linktr.ee/abufaisalashik"))
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "linktr.ee/abufaisalashik", Toast.LENGTH_SHORT).show()
        }
    }

    private fun performLogin(userId: String, password: String) {
        binding.pbLogin.visibility = View.VISIBLE
        binding.btnSignIn.isEnabled = false

        lifecycleScope.launch {
            try {
                val user = PrgApiClient.login(userId, password)
                if (user != null) {
                    val prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE)
                    prefs.edit()
                        .putString(Constants.KEY_USER_CODE, user.id)
                        .putString(Constants.KEY_USER_NAME, user.name)
                        .putBoolean(Constants.KEY_REMEMBER, binding.cbRemember.isChecked)
                        .apply()

                    Toast.makeText(this@LoginActivity, "Welcome, ${user.name}", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this@LoginActivity, StoreActivity::class.java))
                    finish()
                } else {
                    Toast.makeText(this@LoginActivity, "Invalid User ID or Password", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@LoginActivity, "Login failed: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                binding.pbLogin.visibility = View.GONE
                binding.btnSignIn.isEnabled = true
            }
        }
    }
}
