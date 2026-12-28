package com.jmcomic3.legacy.core

class ApiException(
    val code: Int,
    message: String,
    val authError: Boolean = code == 401
) : Exception(message)

internal data class ApiResult(val code: Int, val data: Any?, val errorMsg: String?)
