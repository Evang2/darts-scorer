/* OAuth and Drive v3 transport. Only the account name is retained. Tokens stay in memory. */
package com.evang2.dartsscorer.backup

import android.accounts.Account
import android.app.Activity
import android.content.Context
import androidx.credentials.*
import com.evang2.dartsscorer.BuildConfig
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.*
import kotlinx.coroutines.tasks.await
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * @param activity Foreground picker host.
 * @param alternate Request all Google accounts through the Credential Manager bottom sheet.
 * @return Selected account identifier for separate Drive authorization.
 */
suspend fun chooseAccount(activity: Activity, alternate: Boolean): String {
    val client = BuildConfig.WEB_CLIENT_ID.trim()
    require(client.endsWith(".apps.googleusercontent.com"))
    val option: CredentialOption = if (alternate) {
        GetGoogleIdOption.Builder().setServerClientId(client)
            .setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build()
    } else GetSignInWithGoogleOption.Builder(client).build()
    val result = CredentialManager.create(activity).getCredential(
        activity, GetCredentialRequest.Builder().addCredentialOption(option).build()
    )
    val credential = result.credential as CustomCredential
    require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL)
    return GoogleIdTokenCredential.createFrom(credential.data).id
}

/** @param context Activity or worker. @param email Selected account. @return Grant or foreground consent request. */
suspend fun grant(context: Context, email: String): AuthorizationResult {
    val request = AuthorizationRequest.builder()
        .setAccount(Account(email, "com.google"))
        .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
        .build()
    return Identity.getAuthorizationClient(context).authorize(request).await()
}

/** @property status Drive response code, without private file contents. */
class DriveFailure(val status: Int) : IOException("Drive HTTP $status")

/** @param token Short-lived authorization for one action. All calls run on an IO dispatcher. */
class Drive(private val token: String) {
    /** Restrict redirects so bearer tokens never reach another host. */
    private val http = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(90, TimeUnit.SECONDS).build()

    /** @param request Drive operation. @return Bounded response; never log response bodies. */
    private fun send(request: Request.Builder): ByteArray {
        val call = request.header("Authorization", "Bearer $token").build()
        return http.newCall(call).execute().use { response ->
            if (!response.isSuccessful) throw DriveFailure(response.code)
            requireNotNull(response.body).byteStream().bounded()
        }
    }

    /** @param query App-owned file selector. @return Newest matching file ID, even across sparse pages. */
    private fun find(query: String): String? {
        var page = ""
        do {
            val url = "https://www.googleapis.com/drive/v3/files?spaces=drive&orderBy=modifiedTime%20desc" +
                "&fields=nextPageToken,files(id)&q=" + URLEncoder.encode("trashed=false and $query", "UTF-8") +
                if (page.isEmpty()) "" else "&pageToken=" + URLEncoder.encode(page, "UTF-8")
            val root = JSONObject(String(send(Request.Builder().url(url))))
            val files = root.getJSONArray("files")
            if (files.length() > 0) return files.getJSONObject(0).getString("id")
            page = root.optString("nextPageToken", "")
        } while (page.isNotEmpty())
        return null
    }

    /** @param create Only uploads may create a folder. @return App-owned folder, never a user's unrelated folder. */
    private fun folder(create: Boolean): String {
        val mime = "application/vnd.google-apps.folder"
        val selector = "appProperties has { key='dartsFolder' and value='v1' }"
        find("mimeType='$mime' and $selector")?.let { return it }
        check(create) { "No Darts App folder for this account" }
        val metadata = JSONObject().put("name", "Darts App").put("mimeType", mime)
            .put("appProperties", JSONObject().put("dartsFolder", "v1"))
        return JSONObject(String(send(Request.Builder().url("https://www.googleapis.com/drive/v3/files")
            .post(metadata.toString().toRequestBody("application/json".toMediaType()))))).getString("id")
    }

    /** @param parent Folder ID. @return Only the backup managed by this application. */
    private fun backupId(parent: String) =
        find("'$parent' in parents and appProperties has { key='dartsBackup' and value='v1' }")

    /** @return Downloaded snapshot. Nothing is imported until the user confirms the preview. */
    fun download(): ByteArray {
        val id = checkNotNull(backupId(folder(false))) { "No backup for this account" }
        return send(Request.Builder().url("https://www.googleapis.com/drive/v3/files/$id?alt=media"))
    }

    /** @param bytes Full snapshot. Update the same file after the initial multipart creation. */
    fun upload(bytes: ByteArray) {
        val parent = folder(true)
        val existing = backupId(parent)
        val url = "https://www.googleapis.com/upload/drive/v3/files"
        val content = bytes.toRequestBody("application/json".toMediaType())
        if (existing != null) {
            send(Request.Builder().url("$url/$existing?uploadType=media").patch(content))
        } else {
            val metadata = JSONObject().put("name", "DartsScorer.json").put("parents", JSONArray().put(parent))
                .put("appProperties", JSONObject().put("dartsBackup", "v1"))
            val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart(metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(content).build()
            send(Request.Builder().url("$url?uploadType=multipart").post(body))
        }
    }
}
