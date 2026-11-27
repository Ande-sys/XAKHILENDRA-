package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.app
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore

/**
 * Centralized Firebase service accessor enforcing the named Firestore database ID
 * from firebase_applet_config.xml and lazy Firebase AI Logic initialization.
 */
object FirebaseProvider {
    @Volatile
    private var cachedFirestore: FirebaseFirestore? = null

    fun firestore(context: Context): FirebaseFirestore {
        return cachedFirestore ?: synchronized(this) {
            cachedFirestore ?: run {
                val dbId = context.getString(R.string.firestore_database_id)
                Firebase.firestore(Firebase.app, dbId).also { cachedFirestore = it }
            }
        }
    }

    val auth: FirebaseAuth
        get() = Firebase.auth

    val ai: FirebaseAI by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }
}
