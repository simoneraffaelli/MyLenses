# Negozio Android · client del pilota

La scheda resta su Coming Soon. Aprire l'app, le scorte o la scheda non interroga il catalogo. Il collegamento alla UI e il consenso alla pubblicazione restano separati. Le risposte del pilota devono avere `publishable=false`.

## Lettura

Il punto di accesso è `RepositoryManager.storeRepository`. Usarlo in una coroutine limitata alla schermata. Il paese va scelto esplicitamente come destinazione di consegna.

```kotlin
val store = RepositoryManager.storeRepository
val request = StoreRequest.products(market = "IT", limit = 25)
val result = store.load(request)
if (result is StoreResult.Loaded) {
    val items = result.data.items
    val nextRequest = result.next
    // Conservare nextRequest per lo scorrimento. Se è null la lista è completa.
}
```

| Richiesta | Uso |
| --- | --- |
| `markets()` | Paesi configurati e stato |
| `filters(market)` | Marche, formati e negozi |
| `products(market)` | Modelli con migliore prezzo consegnato per opzione |
| `deals(market)` | Confronti competitivi, profilo e conferma storica |
| `product(market, productId, revision)` | Dettaglio tramite ID restituito dal server |
| `offers(market, productId, StoreFormat(pack, boxes), revision = revision)` | Venditori per la medesima quantità |

- Usare `Loaded.next` per continuare e `context.revision` per passare dalla lista al dettaglio e al confronto. Se `restarted` è vero, sostituire la lista dopo il cambio di revisione. Il client riparte al massimo una volta.
- Con `Inactive` o `Failure` togliere prezzi e link. Distinguere il paese non supportato dalla lista vuota di un mercato attivo. Con un cambio di paese annullare la lettura, svuotare la UI e chiamare `clearCache()`.
- Richiamare la lettura al ritorno in primo piano e a `context.expiresAt`. Nessun aggiornamento in background. La cache privata contiene al massimo 12 risposte in RAM, sempre riconvalidate. Le ricerche testuali, il dettaglio e `no-store` sono esclusi.
- Con `retryAfterSeconds` attendere prima del nuovo tentativo. La pausa vale per tutte le letture anche svuotando la cache. Nessun tentativo automatico su 429 o 503.
- Prezzi in centesimi e importi unitari decimali. Spedizione nulla indica una stima assente, zero indica consegna gratuita. La disponibilità è generica. Il confronto con altri venditori non attesta uno sconto.
- Non precompilare ricerche con scorte, prescrizioni o promemoria. `StoreSearch` respinge alcuni input riconoscibili, senza garantire l'anonimato del testo libero. Validare il testo nella UI prima di costruire la richiesta. I parametri non validi sollevano `IllegalArgumentException`.

## Autenticazione e verifica

Il solo client Retrofit del Negozio invia `X-Firebase-AppCheck` all'origine HTTPS fissa `api.mylenses.app`, senza redirect, log HTTP o Bearer. App Check viene inizializzato alla prima lettura senza rinnovo in background. Dopo un 401 viene chiesto all'SDK un solo rinnovo forzato. Se il canale è indisponibile, il resto dell'app resta indipendente.

La variante release usa Play Integrity. Solo debug include il provider debug. Non autorizzare il client debug sul server di produzione. Non inserire segreti di debug nei sorgenti, nei log condivisi o nelle Actions.

Eseguire `./gradlew :app:testDebugUnitTest` per il repository e `./gradlew :app:connectedDebugAndroidTest` su emulatore per il client HTTP. Il campione `app/src/test/resources/store/mobile.json` proviene dalle sei risposte offline di `backend.store.endpoint` sul catalogo sintetico dei test del backend. Il test di Retrofit intercetta le richieste prima della rete.

Per la prima prova reale servirà una build sul canale interno di Play con una lettura esplicita collegata alla UI e il backend abilitato alla sola app release. Verificare mercati, primo catalogo, riconvalida, canale sospeso e funzionamento di scorte e promemoria. Questa fase non abilita l'accesso remoto e non pubblica una build.
