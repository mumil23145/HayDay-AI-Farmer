package com.hayday.aifarmer.ai

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

/**
 * Native, open-source Sign in with ChatGPT client.
 *
 * Uses the documented dynamic-client + loopback OAuth flow. No API key,
 * client secret, embedded web view, external backend, or ChatGPT password
 * is used. Credentials are encrypted with an Android Keystore AES key.
 */
class ChatGptPlanAuth(context: Context) {
    data class Session(
        val email: String,
        val subject: String,
        val clientId: String,
        val accessToken: String,
        val refreshToken: String,
        val idToken: String,
        val expiresAtEpochSeconds: Long,
        val scopes: Set<String>
    ) {
        val canUseChatGptPlan: Boolean get() = "chatgpt.tokens.use.direct" in scopes
    }

    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun signIn(activity: Activity, callback: (Result<Session>) -> Unit) {
        Thread({
            try {
                val result = performSignIn(activity)
                mainHandler.post { callback(Result.success(result)) }
            } catch (error: Exception) {
                mainHandler.post { callback(Result.failure(error)) }
            }
        }, "ChatGPTSignIn").start()
    }

    fun currentSession(): Session? = try {
        val encoded = preferences.getString(ENCRYPTED_SESSION, null) ?: return null
        decrypt(encoded)?.let(::decodeSession)
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun validSession(): Session {
        val session = currentSession() ?: error("Connect your ChatGPT account first.")
        if (session.expiresAtEpochSeconds > System.currentTimeMillis() / 1000L + 120L) {
            check(session.canUseChatGptPlan) { "ChatGPT plan usage permission was not granted." }
            return session
        }
        return refresh(session)
    }

    @Synchronized
    fun signOut() {
        preferences.edit().remove(ENCRYPTED_SESSION).apply()
    }

    private fun performSignIn(activity: Activity): Session {
        val hostId = preferences.getString(HOST_ID, null) ?: ("urn:uuid:" + UUID.randomUUID()).also {
            preferences.edit().putString(HOST_ID, it).apply()
        }
        val state = randomUrlSafe(32)
        val nonce = randomUrlSafe(32)
        val verifier = randomUrlSafe(48)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        val server = try {
            ServerSocket(1455, 1, InetAddress.getByName("127.0.0.1"))
        } catch (_: Exception) {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        }
        server.soTimeout = CALLBACK_TIMEOUT_MS
        val redirectUri = "http://127.0.0.1:${server.localPort}/auth/callback"
        val scope = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"
        val authorizationUrl = Uri.parse(AUTHORIZATION_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", DYNAMIC_CLIENT_ID)
            .appendQueryParameter("agent_name_hint", APP_NAME)
            .appendQueryParameter("ext_agent_host_id", hostId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", scope)
            .appendQueryParameter("resource", RESOURCE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("nonce", nonce)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()

        try {
            activity.runOnUiThread {
                activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, authorizationUrl))
            }
            val callbackParams = server.use { receiveCallback(it) }
            if (callbackParams["error"] != null) {
                error("ChatGPT authorization was not completed: ${callbackParams["error"]}")
            }
            require(callbackParams["state"] == state) { "OAuth state validation failed." }
            val code = callbackParams["code"] ?: error("The authorization callback did not include a code.")
            val issuedClientId = callbackParams["client_id"] ?: error("OpenAI did not return the registered client ID.")
            require(issuedClientId.startsWith("oaiapp_")) { "OpenAI returned an unexpected client registration." }

            val tokenJson = postForm(TOKEN_ENDPOINT, mapOf(
                "grant_type" to "authorization_code",
                "client_id" to issuedClientId,
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to redirectUri,
                "resource" to RESOURCE
            ))
            val idToken = tokenJson.getString("id_token")
            val identity = verifyIdToken(idToken, issuedClientId, nonce)
            val scopes = tokenJson.optString("scope", callbackParams["scope"] ?: "")
                .split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
            require("chatgpt.tokens.use.direct" in scopes) {
                "Sign-in succeeded, but permission to use your ChatGPT plan was not granted. Reconnect and approve that permission."
            }
            val session = Session(
                email = identity.first,
                subject = identity.second,
                clientId = issuedClientId,
                accessToken = tokenJson.getString("access_token"),
                refreshToken = tokenJson.getString("refresh_token"),
                idToken = idToken,
                expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + tokenJson.getLong("expires_in"),
                scopes = scopes
            )
            saveSession(session)
            return session
        } finally {
            try { server.close() } catch (_: Exception) { }
        }
    }

    private fun receiveCallback(server: ServerSocket): Map<String, String> {
        server.accept().use { socket ->
            socket.soTimeout = CALLBACK_TIMEOUT_MS
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: error("Empty OAuth callback.")
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val target = requestLine.split(" ").getOrNull(1) ?: error("Invalid OAuth callback request.")
            val query = target.substringAfter('?', "")
            val params = query.split('&').filter { it.isNotBlank() }.associate {
                val pair = it.split('=', limit = 2)
                URLDecoder.decode(pair[0], "UTF-8") to
                    URLDecoder.decode(pair.getOrElse(1) { "" }, "UTF-8")
            }
            val body = "HayDay AI Farmer: ChatGPT authorization received. You can return to the app."
            val bytes = body.toByteArray(Charsets.UTF_8)
            val response = "HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(response.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
            return params
        }
    }

    private fun verifyIdToken(token: String, clientId: String, expectedNonce: String): Pair<String, String> {
        val parts = token.split('.')
        require(parts.size == 3) { "OpenAI returned a malformed ID token." }
        val header = JSONObject(String(decodeUrlSafe(parts[0]), Charsets.UTF_8))
        require(header.optString("alg") == "RS256") { "Unsupported ID-token signing algorithm." }
        val kid = header.getString("kid")
        val discovery = getJson("https://auth.openai.com/.well-known/openid-configuration")
        val jwks = getJson(discovery.getString("jwks_uri"))
        val keys = jwks.getJSONArray("keys")
        val jwk = (0 until keys.length()).map { keys.getJSONObject(it) }
            .firstOrNull { it.optString("kid") == kid && it.optString("kty") == "RSA" }
            ?: error("Could not find the OpenAI signing key.")

        val modulus = BigInteger(1, decodeUrlSafe(jwk.getString("n")))
        val exponent = BigInteger(1, decodeUrlSafe(jwk.getString("e")))
        val publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(modulus, exponent))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
        require(verifier.verify(decodeUrlSafe(parts[2]))) { "OpenAI ID-token signature verification failed." }

        val claims = JSONObject(String(decodeUrlSafe(parts[1]), Charsets.UTF_8))
        require(claims.optString("iss") == discovery.optString("issuer", "https://auth.openai.com")) {
            "Unexpected ID-token issuer."
        }
        val audience = claims.opt("aud")
        val audienceMatches = when (audience) {
            is String -> audience == clientId
            is JSONArray -> (0 until audience.length()).any { audience.optString(it) == clientId }
            else -> false
        }
        require(audienceMatches) { "ID-token audience does not match this app registration." }
        require(claims.optLong("exp", 0L) > System.currentTimeMillis() / 1000L) {
            "OpenAI ID token has expired."
        }
        require(claims.optString("nonce") == expectedNonce) { "ID-token nonce validation failed." }
        val subject = claims.getString("sub")
        val email = claims.optString("email", "")
        return email to subject
    }

    private fun refresh(old: Session): Session {
        val token = postForm(TOKEN_ENDPOINT, mapOf(
            "grant_type" to "refresh_token",
            "client_id" to old.clientId,
            "refresh_token" to old.refreshToken,
            "resource" to RESOURCE
        ))
        val scopes = token.optString("scope", old.scopes.joinToString(" "))
            .split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
        val updated = old.copy(
            accessToken = token.getString("access_token"),
            refreshToken = token.optString("refresh_token", old.refreshToken),
            expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + token.getLong("expires_in"),
            scopes = scopes
        )
        saveSession(updated)
        return updated
    }

    private fun postForm(endpoint: String, values: Map<String, String>): JSONObject {
        val body = values.entries.joinToString("&") {
            "${encode(it.key)}=${encode(it.value)}"
        }
        val connection = URL(endpoint).openConnection() as HttpsURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (status !in 200..299) error("ChatGPT authorization request failed (HTTP $status): ${safeError(text)}")
        return JSONObject(text)
    }

    private fun getJson(endpoint: String): JSONObject {
        val connection = URL(endpoint).openConnection() as HttpsURLConnection
        connection.connectTimeout = NETWORK_TIMEOUT_MS
        connection.readTimeout = NETWORK_TIMEOUT_MS
        val status = connection.responseCode
        val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (status !in 200..299) error("OpenAI identity metadata request failed (HTTP $status).")
        return JSONObject(text)
    }

    private fun safeError(value: String): String =
        try { JSONObject(value).optString("error_description", JSONObject(value).optString("error", "Request rejected")) }
        catch (_: Exception) { "Request rejected" }

    private fun saveSession(session: Session) {
        val json = JSONObject().apply {
            put("email", session.email)
            put("subject", session.subject)
            put("client_id", session.clientId)
            put("access_token", session.accessToken)
            put("refresh_token", session.refreshToken)
            put("id_token", session.idToken)
            put("expires_at", session.expiresAtEpochSeconds)
            put("scopes", JSONArray(session.scopes.toList()))
        }
        val encrypted = encrypt(json.toString())
        check(preferences.edit().putString(ENCRYPTED_SESSION, encrypted).commit()) {
            "Could not securely save the ChatGPT connection."
        }
    }

    private fun decodeSession(value: String): Session {
        val json = JSONObject(value)
        val scopesJson = json.getJSONArray("scopes")
        val scopes = (0 until scopesJson.length()).map { scopesJson.getString(it) }.toSet()
        return Session(
            email = json.getString("email"),
            subject = json.getString("subject"),
            clientId = json.getString("client_id"),
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            idToken = json.getString("id_token"),
            expiresAtEpochSeconds = json.getLong("expires_at"),
            scopes = scopes
        )
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + encrypted
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > GCM_IV_BYTES)
        val iv = payload.copyOfRange(0, GCM_IV_BYTES)
        val encrypted = payload.copyOfRange(GCM_IV_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): java.security.Key {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(KEY_ALIAS, null)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount).also(SecureRandom()::nextBytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun decodeUrlSafe(value: String): ByteArray =
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val APP_NAME = "HayDay AI Farmer"
        private const val PREFS = "chatgpt_plan_connection"
        private const val HOST_ID = "ext_agent_host_id"
        private const val ENCRYPTED_SESSION = "encrypted_session"
        private const val KEY_ALIAS = "hayday_chatgpt_oauth_aes"
        private const val GCM_IV_BYTES = 12
        private const val CALLBACK_TIMEOUT_MS = 180_000
        private const val NETWORK_TIMEOUT_MS = 20_000
        private const val DYNAMIC_CLIENT_ID = "dynamic_agent_client"
        private const val RESOURCE = "https://api.openai.com/v1"
        private const val AUTHORIZATION_ENDPOINT = "https://auth.openai.com/api/accounts/authorize"
        private const val TOKEN_ENDPOINT = "https://auth.openai.com/api/accounts/oauth/token"
    }
}
