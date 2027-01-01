package com.jmcomic3.legacy.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.Window
import android.view.WindowManager
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.databinding.DialogMathCaptchaBinding
import kotlin.random.Random

/**
 * 本地生成的算术验证弹窗（图4 样式）：随机加减法，答对后回调 [onPass]，
 * 答错或点刷新都会换一题。题目完全在本地生成与校验，不依赖服务器。
 */
object MathCaptchaDialog {

    fun show(activity: Activity, onPass: () -> Unit) {
        if (activity.isFinishing) return
        val binding = DialogMathCaptchaBinding.inflate(LayoutInflater.from(activity))
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)

        fun newQuestion() {
            val a = Random.nextInt(2, 20)
            val b = Random.nextInt(1, 20)
            val question: String
            val answer: Int
            if (Random.nextBoolean()) {
                question = "$a + $b ="
                answer = a + b
            } else {
                val big = maxOf(a, b)
                val small = minOf(a, b)
                question = "$big - $small ="
                answer = big - small
            }
            binding.tvQuestion.text = question
            binding.etAnswer.setText("")
            binding.etAnswer.tag = answer
        }
        newQuestion()

        binding.btnRefresh.setOnClickListener { newQuestion() }
        binding.btnCancel.setOnClickListener { dialog.dismiss() }
        binding.btnConfirm.setOnClickListener {
            val input = binding.etAnswer.text?.toString()?.trim().orEmpty()
            val expected = binding.etAnswer.tag as? Int
            if (expected != null && input.toIntOrNull() == expected) {
                dialog.dismiss()
                onPass()
            } else {
                activity.toast(R.string.math_captcha_wrong)
                newQuestion()
            }
        }
        dialog.show()
        val width = (activity.resources.displayMetrics.widthPixels * 0.86f).toInt()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        binding.etAnswer.requestFocus()
    }
}
