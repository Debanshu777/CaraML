package com.debanshu777.caraml.core.recommendation

/**
 * Persistence namespace for the native source pair and integration behavior.
 * Runtime-reported engine labels are diagnostic evidence only and must never replace this key.
 */
// Both native engines and their shared GGML implementation changed; do not reuse
// earlier compatibility failures or performance observations for this build.
const val NATIVE_LOAD_ENGINE_VERSION = "caraml-native-20261226-525dba5-0a45f1e-params1"
