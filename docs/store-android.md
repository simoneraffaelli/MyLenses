# Negozio Android · client del pilota

La versione 109 è riservata ai test interni. La scheda Negozio presenta una scelta esplicita di consegna in Italia. Non interroga il catalogo finché non viene selezionata. Le risposte del pilota devono avere `publishable=false`. Non ci sono acquisti in app.

| Variante | Dati e accesso |
| --- | --- |
| Debug 109 | Esempi sintetici locali con etichetta Demo offline. Nessun accesso Firebase o HTTP per il Negozio. |
| Release 109 | Solo dati live del backend e Play Integrity. Nessun ripiego sui dati demo. |
| Versione senza marcatore | Coming Soon. Nessun modello o richiesta del Negozio nella navigazione attiva. |

La scelta di consegna e la vista corrente sopravvivono alla ricreazione della schermata. Offerte e Catalogo condividono la ricerca per marca e modello. Il testo resta in memoria, filtra soltanto i risultati caricati e non viene inviato ai server. Non vengono lette le lenti salvate sul dispositivo.

Offerte e Catalogo caricano fino a 100 risultati per pagina, senza chiamate per ogni riga. La scheda di confronto mostra al massimo 100 prezzi dello stesso modello, formato e numero di scatole. Una revisione cambiata durante il confronto chiude la scheda e ricarica la lista. Un mercato inattivo o un errore rimuove i prezzi precedenti.

## Siti dei venditori

Nella build interna successiva alla 109, le righe con la freccia esterna aprono la scheda del prodotto solo su azione dell’utente. Il client verifica che il confronto live sia ancora valido, che la riga gli appartenga e che il dominio HTTPS corrisponda al negozio. Invia ad Android il solo URL tramite `ACTION_VIEW`, senza parametri di ricerca, token, dati personali o intestazioni dell’API. Il sito esterno riceve la normale visita dal dispositivo. La demo non apre link.

Quando si aggiunge un venditore al backend, verificare il dominio anche in `SellerLink.kt`. Le righe di venditori sconosciuti restano consultabili senza collegamento. Al ritorno dal sito si aggiornano i dati e si riapre il confronto se la prima pagina contiene ancora il modello e la stessa quantità.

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

## Prova con Google Play

1. Verificare che il codice 109 sia libero e che la 108 non debba più essere promossa dal canale interno. Portare la revisione verificata su `main` e usare [Publish Internal](google-play.md) con codice 109.
2. Installare dal canale interno con un account di test. Non usare l'APK di debug per verificare Play Integrity. Con accesso Android sospeso sul server, scegliere **Consegna in Italia** e verificare che non compaiano prezzi. Controllare scorte e promemoria.
3. Per la prova autorizzata abilitare `ML_APP_CHECK_ENABLED=true` sul backend configurato con il solo App ID di release, applicare la modifica e riprovare. Controllare offerte, catalogo, confronto con spedizione, ricerca, aggiornamento e ritorno in primo piano. Non copiare token nei log.
4. A fine prova riportare il canale Android su `false` e applicare la modifica. Verificare che un aggiornamento tolga le schede precedenti. Il test di accesso non autorizza la pubblicazione dei dati.

Se il rilascio del pilota viene annullato, il marcatore della 109 va comunque conservato. Per la produzione usare un nuovo codice senza marcatore.
