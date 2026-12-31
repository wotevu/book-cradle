package io.github.wotevu.bookcradle

import kotlinx.coroutines.runBlocking
import org.junit.Assert

/** JUnit's assertThrows for calls that wait. */
fun <T : Throwable> assertThrows(type: Class<T>, call: suspend () -> Unit): T =
    Assert.assertThrows(type) { runBlocking { call() } }
