package com.example.cofresenhas

import java.util.UUID

/** Uma credencial guardada no cofre. */
data class PasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val service: String,
    val username: String,
    val password: String
)
