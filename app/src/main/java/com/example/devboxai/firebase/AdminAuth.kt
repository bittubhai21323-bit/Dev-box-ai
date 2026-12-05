package com.example.devboxai.firebase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

object AdminAuth {
    suspend fun signIn(email: String, password: String): Result<String> = try {
        if (email.isBlank() || password.isBlank()) return Result.failure(Exception("Email/password khaali hai"))
        val auth = FirebaseInit.auth ?: return Result.failure(Exception("Firebase not configured"))
        val result = auth.signInWithEmailAndPassword(email, password).await()
        // Bug fix: user null ho to "" uid ko success mat mano.
        val uid = result.user?.uid
        if (uid.isNullOrBlank()) Result.failure(Exception("Sign-in fail: user nahi mila"))
        else Result.success(uid)
    } catch (e: CancellationException) { throw e }
      catch (e: Exception) { Result.failure(e) }

    suspend fun signUp(email: String, password: String): Result<String> = try {
        if (email.isBlank() || password.isBlank()) return Result.failure(Exception("Email/password khaali hai"))
        val auth = FirebaseInit.auth ?: return Result.failure(Exception("Firebase not configured"))
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val uid = result.user?.uid
        if (uid.isNullOrBlank()) Result.failure(Exception("Sign-up fail: user nahi mila"))
        else Result.success(uid)
    } catch (e: CancellationException) { throw e }
      catch (e: Exception) { Result.failure(e) }

    fun signOut() = FirebaseInit.auth?.signOut()
    val currentUid: String? get() = FirebaseInit.auth?.currentUser?.uid
    val isSignedIn: Boolean get() = FirebaseInit.auth?.currentUser != null
}
