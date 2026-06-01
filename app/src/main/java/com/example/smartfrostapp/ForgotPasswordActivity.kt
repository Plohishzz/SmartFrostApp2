package com.example.smartfrostapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.smartfrostapp.databinding.ScreenForgotPasswordBinding
import com.example.smartfrostapp.network.ApiClient
import kotlinx.coroutines.launch

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ScreenForgotPasswordBinding
    private var userEmail = ""
    private var verificationToken = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ScreenForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupPasswordToggles()

        binding.sendCodeButton.setOnClickListener {
            val email = binding.emailEditText.text.toString().trim()
            if (email.isNotEmpty() && android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                userEmail = email
                sendCode(email)
            } else {
                showError("Введите корректный Email")
            }
        }

        binding.verifyCodeButton.setOnClickListener {
            val code = binding.codeEditText.text.toString().trim()
            if (code.length == 6) {
                verifyCode(userEmail, code)
            } else {
                showError("Введите 6-значный код")
            }
        }

        binding.resendCodeLink.setOnClickListener {
            if (userEmail.isNotEmpty()) {
                sendCode(userEmail)
            }
        }

        binding.savePasswordButton.setOnClickListener {
            val newPass = binding.newPasswordEditText.text.toString()
            val confirmPass = binding.confirmPasswordEditText.text.toString()
            if (newPass.length < 6) {
                showError("Пароль должен быть не менее 6 символов")
                return@setOnClickListener
            }
            if (newPass != confirmPass) {
                showError("Пароли не совпадают")
                return@setOnClickListener
            }
            resetPassword(newPass)
        }

        binding.backToLoginLink.setOnClickListener {
            finish()
        }
    }

    private fun setupPasswordToggles() {
        var newPassVisible = false
        var confirmPassVisible = false

        binding.newPasswordToggle.setOnClickListener {
            newPassVisible = !newPassVisible
            binding.newPasswordEditText.inputType = if (newPassVisible) {
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            binding.newPasswordToggle.setImageResource(
                if (newPassVisible) android.R.drawable.ic_menu_view
                else android.R.drawable.ic_lock_idle_lock
            )
        }

        binding.confirmPasswordToggle.setOnClickListener {
            confirmPassVisible = !confirmPassVisible
            binding.confirmPasswordEditText.inputType = if (confirmPassVisible) {
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            binding.confirmPasswordToggle.setImageResource(
                if (confirmPassVisible) android.R.drawable.ic_menu_view
                else android.R.drawable.ic_lock_idle_lock
            )
        }
    }

    private fun sendCode(email: String) {
        binding.sendCodeButton.isEnabled = false
        hideError()
        binding.forgotSubtitle.text = "Отправляем код на $email..."

        lifecycleScope.launch {
            val result = ApiClient.sendVerificationCode(email)
            runOnUiThread {
                binding.sendCodeButton.isEnabled = true
                result.fold(
                    onSuccess = {
                        binding.forgotSubtitle.text = "Мы отправили 6-значный код на $email"
                        binding.stepEmail.visibility = View.GONE
                        binding.stepCode.visibility = View.VISIBLE
                    },
                    onFailure = { error ->
                        binding.forgotSubtitle.text = "Введите email, указанный при регистрации"
                        showError(error.message ?: "Ошибка отправки кода")
                    }
                )
            }
        }
    }

    private fun verifyCode(email: String, code: String) {
        binding.verifyCodeButton.isEnabled = false
        hideError()
        binding.forgotSubtitle.text = "Проверяем код..."

        lifecycleScope.launch {
            val result = ApiClient.verifyCode(email, code)
            runOnUiThread {
                binding.verifyCodeButton.isEnabled = true
                result.fold(
                    onSuccess = { token ->
                        verificationToken = token
                        binding.forgotSubtitle.text = "Код подтвержден. Введите новый пароль."
                        binding.stepCode.visibility = View.GONE
                        binding.stepPassword.visibility = View.VISIBLE
                    },
                    onFailure = { error ->
                        binding.forgotSubtitle.text = "Мы отправили 6-значный код на $email"
                        showError(error.message ?: "Неверный код")
                    }
                )
            }
        }
    }

    private fun resetPassword(newPassword: String) {
        binding.savePasswordButton.isEnabled = false
        hideError()
        binding.forgotSubtitle.text = "Сохраняем новый пароль..."

        lifecycleScope.launch {
            val result = ApiClient.resetPassword(verificationToken, newPassword)
            runOnUiThread {
                binding.savePasswordButton.isEnabled = true
                result.fold(
                    onSuccess = {
                        Toast.makeText(this@ForgotPasswordActivity, "Пароль успешно изменен!", Toast.LENGTH_SHORT).show()
                        val intent = Intent(this@ForgotPasswordActivity, MainActivity::class.java)
                        intent.putExtra("go_to_login", true)
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        finish()
                    },
                    onFailure = { error ->
                        binding.forgotSubtitle.text = "Код подтвержден. Введите новый пароль."
                        showError(error.message ?: "Ошибка смены пароля")
                    }
                )
            }
        }
    }

    private fun showError(msg: String) {
        binding.errorText.text = msg
        binding.errorText.visibility = View.VISIBLE
    }

    private fun hideError() {
        binding.errorText.visibility = View.GONE
    }
}
