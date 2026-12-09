#!/usr/bin/env python3
"""Fa girare le chiamate asincrone del nucleo fuori dal thread principale.

I legami Kotlin di UniFFI interrogano il future di Rust sul thread di chi
chiama: da una schermata Compose è il thread principale. Così il lavoro
sincrono del nucleo fra un'attesa e l'altra (MLS, la cassaforte col
Keystore) bloccava l'interfaccia, fino a non far aprire nemmeno la
Diagnostica. Su iPhone non succede: in Swift le funzioni async non legate
a un attore girano già fuori dal main.

Qui si rinomina `uniffiRustCallAsync` e la si avvolge in
`withContext(Dispatchers.IO)`. Se la coroutine viene annullata prima che il
blocco parta, il future si libera lo stesso.

    fuori-dal-main.py <file .kt dei legami>
"""
import sys

percorso = sys.argv[1]
testo = open(percorso, encoding="utf-8").read()
firma = "internal suspend fun<T, F, E: kotlin.Exception> uniffiRustCallAsync("
if testo.count(firma) != 1:
    sys.exit("fuori-dal-main: uniffiRustCallAsync non trovata (UniFFI cambiato?)")
testo = testo.replace(
    firma, "internal suspend fun<T, F, E: kotlin.Exception> uniffiRustCallAsyncSulPosto("
)
testo += '''

/** Vedi apps/android/scripts/fuori-dal-main.py. */
internal suspend fun<T, F, E: kotlin.Exception> uniffiRustCallAsync(
    rustFuture: Long,
    pollFunc: (Long, UniffiRustFutureContinuationCallback, Long) -> Unit,
    completeFunc: (Long, UniffiRustCallStatus) -> F,
    freeFunc: (Long) -> Unit,
    liftFunc: (F) -> T,
    errorHandler: UniffiRustCallStatusErrorHandler<E>
): T {
    val partito = java.util.concurrent.atomic.AtomicBoolean(false)
    try {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            partito.set(true)
            uniffiRustCallAsyncSulPosto(rustFuture, pollFunc, completeFunc, freeFunc, liftFunc, errorHandler)
        }
    } finally {
        if (partito.compareAndSet(false, true)) freeFunc(rustFuture)
    }
}
'''
open(percorso, "w", encoding="utf-8").write(testo)
print("fuori-dal-main: chiamate del nucleo su Dispatchers.IO")
