package com.gces.placement.student.core

/** Password rules shared by setup, change and reset (same as the web checklist and the server). */
object Passwords {

    /** Checklist rows; the register-number rule is shown only when the register number is known. */
    fun rules(password: String, registerNumber: String?): List<Pair<String, Boolean>> = buildList {
        add("At least 8 characters" to (password.length >= 8))
        add("An uppercase letter" to password.any { it.isUpperCase() })
        add("A lowercase letter" to password.any { it.isLowerCase() })
        add("A digit" to password.any { it.isDigit() })
        if (!registerNumber.isNullOrBlank()) {
            add("Not your register number" to (password.isNotEmpty() && !password.equals(registerNumber.trim(), ignoreCase = true)))
        }
    }

    /** Errors keyed "password" / "confirm" (empty when valid). */
    fun validateNew(password: String, confirm: String, registerNumber: String?): Map<String, String> {
        val e = linkedMapOf<String, String>()
        when {
            password.isEmpty() -> e["password"] = "New password is required"
            rules(password, registerNumber).any { !it.second } -> e["password"] = "The password does not meet all the rules below"
            password.toByteArray(Charsets.UTF_8).size > 72 -> e["password"] = "Password cannot be longer than 72 bytes"
        }
        when {
            confirm.isEmpty() -> e["confirm"] = "Confirm your new password"
            confirm != password -> e["confirm"] = "Passwords do not match"
        }
        return e
    }
}
