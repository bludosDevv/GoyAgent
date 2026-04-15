package com.bludos.goyagent

import android.content.Context
import android.content.SharedPreferences

object SettingsManager {
    private const val PREFS_NAME = "goyagent_prefs"
    private const val KEY_API_TOKEN = "api_token"
    private const val KEY_ENDPOINT = "api_endpoint"
    private const val KEY_GITHUB_TOKEN = "github_token"

    private fun getPrefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(context: Context, token: String) = getPrefs(context).edit().putString(KEY_API_TOKEN, token).apply()
    fun getApiKey(context: Context): String? = getPrefs(context).getString(KEY_API_TOKEN, null)

    fun saveEndpoint(context: Context, endpoint: String) = getPrefs(context).edit().putString(KEY_ENDPOINT, endpoint).apply()
    fun getEndpoint(context: Context): String = getPrefs(context).getString(KEY_ENDPOINT, "v1/chat/completions")!!

    fun saveGithubToken(context: Context, token: String) = getPrefs(context).edit().putString(KEY_GITHUB_TOKEN, token).apply()
    fun getGithubToken(context: Context): String? = getPrefs(context).getString(KEY_GITHUB_TOKEN, null)
}
