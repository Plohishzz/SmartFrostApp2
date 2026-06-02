package com.example.smartfrostapp.network

import android.util.Log
import com.example.smartfrostapp.data.model.Product
import com.example.smartfrostapp.utils.NetworkConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object ApiClient {

    private const val TAG = "ApiClient"

    // ==================== AUTH ====================

    suspend fun sendVerificationCode(email: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}verification-code?email=${URLEncoder.encode(email, "UTF-8")}")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("Код отправлен на $email")
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "sendVerificationCode error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun verifyCode(email: String, code: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}verification-code")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("email", email)
                put("code", code)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")
            if (message == "ok") {
                val token = json.optString("token", "")
                Result.success(token)
            } else {
                Result.failure(Exception("Неверный код"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "verifyCode error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun register(name: String, email: String, password: String, verificationToken: String): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}users")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("name", name)
                put("email", email)
                put("password", password)
                put("token", verificationToken)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val inputStream = if (responseCode == 200) connection.inputStream else connection.errorStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            when (message) {
                "ok" -> {
                    val userId = json.optInt("user_id", 0)
                    val token = json.optString("token", "")
                    Result.success(AuthResponse(userId, token, "ok"))
                }
                "email exists" -> Result.failure(Exception("Этот Email уже зарегистрирован"))
                "bad token" -> Result.failure(Exception("Токен верификации недействителен"))
                else -> Result.failure(Exception("Ошибка регистрации: $message"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "register error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun login(email: String, password: String): Result<AuthResponse> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}login")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("email", email)
                put("password", password)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val inputStream = if (responseCode == 200) connection.inputStream else connection.errorStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            if (message == "ok") {
                val userId = json.optInt("user_id", 0)
                val token = json.optString("token", "")
                Result.success(AuthResponse(userId, token, "ok"))
            } else {
                Result.failure(Exception("Неправильная почта или пароль"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "login error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun getUser(token: String): Result<UserInfo> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}users?token=${URLEncoder.encode(token, "UTF-8")}")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val responseCode = connection.responseCode
            if (responseCode == 401) {
                connection.disconnect()
                return@withContext Result.failure(Exception("TOKEN_EXPIRED"))
            }
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            if (message == "ok") {
                val userObj = json.getJSONObject("user")
                Result.success(
                    UserInfo(
                        name = userObj.optString("name", ""),
                        email = userObj.optString("email", ""),
                        avatar = userObj.optString("avatar", "")
                    )
                )
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "getUser error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateUserName(token: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}users/name")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("token", token)
                put("name", newName)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val inputStream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = try { JSONObject(response) } catch (e: Exception) { JSONObject() }
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("ok")
            } else {
                Result.failure(Exception(message.ifEmpty { "Ошибка обновления имени" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "updateUserName error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateUserPassword(token: String, oldPassword: String, newPassword: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}users/password/authorized")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("token", token)
                put("password", newPassword)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val errorStream = if (responseCode !in 200..299) {
                val reader = BufferedReader(InputStreamReader(connection.errorStream))
                val errText = reader.readText()
                reader.close()
                Log.e(TAG, "updateUserPassword error response ($responseCode): $errText")
                connection.errorStream
            } else {
                connection.inputStream
            }
            val reader = BufferedReader(InputStreamReader(errorStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = try { JSONObject(response) } catch (e: Exception) { JSONObject() }
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("ok")
            } else {
                Result.failure(Exception(message.ifEmpty { "Ошибка смены пароля ($responseCode)" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "updateUserPassword error: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== PRODUCTS ====================

    suspend fun getItems(token: String): Result<List<BackendProduct>> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}items?token=${URLEncoder.encode(token, "UTF-8")}")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val responseCode = connection.responseCode
            if (responseCode == 401) {
                return@withContext Result.failure(Exception("TOKEN_EXPIRED"))
            }
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            if (message == "ok") {
                val itemsArray = json.getJSONArray("items")
                val products = mutableListOf<BackendProduct>()
                for (i in 0 until itemsArray.length()) {
                    val item = itemsArray.getJSONObject(i)
                    products.add(
                        BackendProduct(
                            id = item.optInt("id", 0),
                            userId = item.optInt("user_id", 0),
                            name = item.optString("name", ""),
                            category = item.optString("category", null),
                            expiration = item.optString("expiration", null),
                            quantity = item.optDouble("quantity", 1.0),
                            unit = item.optString("unit", "шт"),
                            deleted = item.optBoolean("deleted", false)
                        )
                    )
                }
                Result.success(products)
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "getItems error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun addItems(token: String, items: List<BackendProductItem>): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}items")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val itemsArray = JSONArray()
            for (item in items) {
                itemsArray.put(item.toJson())
            }

            val body = JSONObject().apply {
                put("token", token)
                put("items", itemsArray)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("ok")
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "addItems error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun updateItems(token: String, updates: List<Pair<Int, Map<String, Any>>>): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}items")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val itemsUpdArray = JSONArray()
            for ((id, changes) in updates) {
                val pairArray = JSONArray().apply {
                    put(id)
                    val changesObj = JSONObject()
                    for ((key, value) in changes) {
                        when (value) {
                            is String -> changesObj.put(key, value)
                            is Int -> changesObj.put(key, value)
                            is Double -> changesObj.put(key, value)
                            is Boolean -> changesObj.put(key, value)
                            is Map<*, *> -> {
                                val nested = JSONObject()
                                @Suppress("UNCHECKED_CAST")
                                for ((k, v) in value as Map<String, Any>) {
                                    when (v) {
                                        is String -> nested.put(k, v)
                                        is Number -> nested.put(k, v)
                                        is Boolean -> nested.put(k, v)
                                        null -> nested.put(k, JSONObject.NULL)
                                        else -> nested.put(k, v.toString())
                                    }
                                }
                                changesObj.put(key, nested)
                            }
                            null -> changesObj.put(key, JSONObject.NULL)
                            else -> changesObj.put(key, value.toString())
                        }
                    }
                    put(changesObj)
                }
                itemsUpdArray.put(pairArray)
            }

            val body = JSONObject().apply {
                put("token", token)
                put("items_upd", itemsUpdArray)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            Result.success(json.optString("message", ""))
        } catch (e: Exception) {
            Log.e(TAG, "updateItems error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun deleteItems(token: String, itemIds: List<Int>): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}items/delete")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val idsArray = JSONArray()
            for (id in itemIds) {
                idsArray.put(id)
            }

            val body = JSONObject().apply {
                put("token", token)
                put("item_ids", idsArray)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            Result.success(json.optString("message", ""))
        } catch (e: Exception) {
            Log.e(TAG, "deleteItems error: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== NOTIFICATIONS ====================

    suspend fun sendTelToken(authToken: String, telToken: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}notifications/tokens")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("token", authToken)
                put("tel_token", telToken)
                put("email_notification", false)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val inputStream = if (responseCode == 200) connection.inputStream else connection.errorStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("ok")
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "sendTelToken error: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== QR / RECEIPT ====================

    suspend fun scanReceiptQr(token: String, userId: Int, qrRaw: String): Result<List<BackendProductItem>> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}qr-text")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("user_id", userId)
                put("qrraw", qrRaw)
                put("token", token)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            if (message == "ok") {
                val itemsArray = json.getJSONArray("items")
                val items = mutableListOf<BackendProductItem>()
                for (i in 0 until itemsArray.length()) {
                    val obj = itemsArray.getJSONObject(i)
                    items.add(
                        BackendProductItem(
                            name = obj.optString("name", "Неизвестный товар"),
                            quantity = obj.optString("quantity", "1"),
                            unit = obj.optString("unit", "шт"),
                            category = obj.optString("category", "Прочее"),
                            expiration = obj.optString("expiration", null)
                        )
                    )
                }
                Result.success(items)
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "scanReceiptQr error: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== RECIPES ====================

    suspend fun getRecipes(token: String): Result<List<RecipeResponse>> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}recipes?token=${URLEncoder.encode(token, "UTF-8")}")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")

            if (message == "ok") {
                val recipesArray = json.getJSONArray("recipes")
                val recipes = mutableListOf<RecipeResponse>()
                for (i in 0 until recipesArray.length()) {
                    val r = recipesArray.getJSONObject(i)
                    recipes.add(
                        RecipeResponse(
                            id = r.optInt("id", 0),
                            name = r.optString("name", ""),
                            description = r.optString("description", ""),
                            icon = r.optString("icon", "🍽️"),
                            cookTimeMinutes = r.optInt("cook_time_minutes", 30),
                            servings = r.optInt("servings", 2),
                            matchPercent = r.optInt("match_percent", 0),
                            instructions = r.optString("instructions", ""),
                            isAiGenerated = r.optBoolean("is_ai_generated", false),
                            ingredients = parseIngredients(r.optJSONArray("ingredients")),
                            missingIngredients = parseStrings(r.optJSONArray("missing_ingredients")),
                        )
                    )
                }
                Result.success(recipes)
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "getRecipes error: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun generateRecipe(token: String, userProducts: List<Product>): Result<List<RecipeResponse>> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}recipes/generate")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 60000
            connection.readTimeout = 60000

            val productsArray = JSONArray()
            for (p in userProducts) {
                productsArray.put(JSONObject().apply {
                    put("name", p.name)
                    put("category", p.category)
                    put("quantity", p.quantity)
                })
            }

            val body = JSONObject().apply {
                put("token", token)
                put("user_products", productsArray)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val inputStream = if (responseCode == 200) connection.inputStream else connection.errorStream
            val reader = BufferedReader(InputStreamReader(inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = try {
                JSONObject(response)
            } catch (e: Exception) {
                Log.e(TAG, "generateRecipe malformed JSON: ${response.take(200)}")
                return@withContext Result.failure(Exception("Сервер вернул некорректный ответ"))
            }
            val message = json.optString("message", "")

            if (message == "ok") {
                val recipesArray = json.optJSONArray("recipes") ?: throw Exception("Empty recipes")
                val idsArray = json.optJSONArray("recipe_ids")
                val result = mutableListOf<RecipeResponse>()
                for (i in 0 until recipesArray.length()) {
                    try {
                        val recipeObj = recipesArray.getJSONObject(i)
                        val id = idsArray?.optInt(i, 0) ?: 0
                        result.add(
                            RecipeResponse(
                                id = id,
                                name = recipeObj.optString("name", "AI Рецепт"),
                                description = recipeObj.optString("description", ""),
                                icon = recipeObj.optString("icon", "🤖"),
                                cookTimeMinutes = recipeObj.optInt("cook_time_minutes", 30),
                                servings = recipeObj.optInt("servings", 2),
                                matchPercent = 0,
                                instructions = recipeObj.optString("instructions", ""),
                                isAiGenerated = true,
                                ingredients = parseIngredients(recipeObj.optJSONArray("ingredients")),
                                missingIngredients = emptyList(),
                            )
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipping malformed recipe at index $i: ${e.message}")
                    }
                }
                if (result.isEmpty()) {
                    Result.failure(Exception("Не удалось распознать ни один рецепт"))
                } else {
                    Result.success(result)
                }
            } else {
                Result.failure(Exception(message.ifEmpty { "Неизвестная ошибка сервера" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "generateRecipe error: ${e.message}")
            Result.failure(e)
        }
    }

    private fun parseIngredients(array: JSONArray?): List<RecipeIngredientResponse> {
        if (array == null) return emptyList()
        val result = mutableListOf<RecipeIngredientResponse>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            result.add(
                RecipeIngredientResponse(
                    name = obj.optString("name", ""),
                    category = obj.optString("category", ""),
                    quantity = obj.optString("quantity", ""),
                    optional = obj.optBoolean("optional", false),
                )
            )
        }
        return result
    }

    private fun parseStrings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until array.length()) {
            result.add(array.getString(i))
        }
        return result
    }

    suspend fun resetPassword(token: String, newPassword: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = URL("${NetworkConstants.BASE_URL}users/password")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            val body = JSONObject().apply {
                put("token", token)
                put("password", newPassword)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val response = reader.readText()
            reader.close()
            connection.disconnect()

            val json = JSONObject(response)
            val message = json.optString("message", "")
            if (message == "ok") {
                Result.success("ok")
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e(TAG, "resetPassword error: ${e.message}")
            Result.failure(e)
        }
    }

    // ==================== DATA CLASSES ====================

    data class AuthResponse(
        val userId: Int,
        val token: String,
        val message: String
    )

    data class UserInfo(
        val name: String,
        val email: String,
        val avatar: String = ""
    )

    data class BackendProduct(
        val id: Int,
        val userId: Int,
        val name: String,
        val category: String?,
        val expiration: String?,
        val quantity: Double,
        val unit: String,
        val deleted: Boolean
    )

    data class BackendProductItem(
        val name: String,
        val quantity: String,
        val unit: String = "шт",
        val category: String? = null,
        val expiration: String? = null
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("name", name)
            put("quantity", quantity)
            put("unit", unit)
            if (category != null) put("category", category)
            if (expiration != null) put("expiration", expiration)
        }
    }

    data class RecipeResponse(
        val id: Int,
        val name: String,
        val description: String,
        val icon: String,
        val cookTimeMinutes: Int,
        val servings: Int,
        val matchPercent: Int,
        val instructions: String,
        val isAiGenerated: Boolean,
        val ingredients: List<RecipeIngredientResponse>,
        val missingIngredients: List<String>,
    )

    data class RecipeIngredientResponse(
        val name: String,
        val category: String,
        val quantity: String,
        val optional: Boolean,
    )
}
