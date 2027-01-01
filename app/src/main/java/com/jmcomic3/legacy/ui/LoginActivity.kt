package com.jmcomic3.legacy.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.core.ApiClient
import com.jmcomic3.legacy.core.Async
import com.jmcomic3.legacy.core.Session
import com.jmcomic3.legacy.databinding.ActivityLoginBinding
import com.jmcomic3.legacy.ui.widget.setVisible

class LoginActivity : BaseActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var registerMode = false
    private var submitting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.tabLoginBox.setOnClickListener { setMode(false) }
        binding.tabRegisterBox.setOnClickListener { setMode(true) }
        binding.btnSubmit.setOnClickListener { submit() }
        binding.tvAboutLink.setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        setMode(false)
    }

    private fun setMode(register: Boolean) {
        registerMode = register
        binding.toolbarTitle.setText(if (register) R.string.login_tab_register else R.string.login_tab_login)
        binding.etPasswordConfirm.setVisible(register)
        binding.etEmail.setVisible(register)
        binding.genderRow.setVisible(register)
        binding.cbAdult.setVisible(register)
        binding.btnSubmit.setText(if (register) R.string.login_register_submit else R.string.login_submit)

        val orange = ContextCompat.getColor(this, R.color.brand_orange)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)
        binding.tabLogin.setTextColor(if (register) secondary else orange)
        binding.tabRegister.setTextColor(if (register) orange else secondary)
        binding.tabLogin.setTypeface(null, if (register) android.graphics.Typeface.NORMAL else android.graphics.Typeface.BOLD)
        binding.tabRegister.setTypeface(null, if (register) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        binding.indLogin.setVisible(!register)
        binding.indRegister.setVisible(register)
    }

    private fun submit() {
        if (submitting) return
        val username = binding.etUsername.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()
        if (registerMode) {
            val confirm = binding.etPasswordConfirm.text?.toString().orEmpty()
            val email = binding.etEmail.text?.toString()?.trim().orEmpty()
            if (username.isEmpty() || password.isEmpty() || confirm.isEmpty() || email.isEmpty()) {
                toast(R.string.login_fill_all)
                return
            }
            if (password != confirm) {
                toast(R.string.login_password_mismatch)
                return
            }
            if (!binding.cbAdult.isChecked) {
                toast(R.string.login_adult_required)
                return
            }
            val gender = when (binding.genderGroup.checkedRadioButtonId) {
                R.id.rbFemale -> "Female"
                else -> "Male"
            }
            submitting = true
            Async.run({ ApiClient.register(username, password, confirm, email, gender) }) { result ->
                submitting = false
                result.onSuccess { action ->
                    toast(action.msg.ifEmpty { getString(R.string.login_register_success) })
                    if (action.status == "ok" || action.status == "1" || action.status == "success") {
                        binding.etPassword.setText("")
                        binding.etPasswordConfirm.setText("")
                        setMode(false)
                    }
                }.onFailure { error ->
                    toast(error.userMessage(this))
                }
            }
        } else {
            if (username.isEmpty() || password.isEmpty()) {
                toast(R.string.login_fill_all)
                return
            }
            submitting = true
            Async.run({ ApiClient.login(username, password) }) { result ->
                submitting = false
                result.onSuccess { user ->
                    Session.setAuth(user.jwtToken, user)
                    toast(R.string.login_success)
                    setResult(RESULT_OK)
                    finish()
                }.onFailure { error ->
                    toast(error.userMessage(this))
                }
            }
        }
    }
}
