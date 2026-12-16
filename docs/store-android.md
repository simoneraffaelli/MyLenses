# Negozio Android · client del pilota

Le versioni dalla 109 alla 112 sono riservate ai test interni. La 112 (2.0.4-pilot) aggiorna la 111. La scheda Negozio presenta una scelta esplicita di consegna in Italia. Non interroga il catalogo finché non viene selezionata. Le risposte del pilota devono avere `publishable=false`. Non ci sono acquisti in app.

| Variante | Dati e accesso |
| --- | --- |
| Debug 112 | Esempi sintetici locali con etichetta Demo offline. Nessun accesso Firebase o HTTP per il Negozio. |
| Release 112 | Solo dati live del backend e Play Integrity. Nessun ripiego sui dati demo. |
| Versione senza marcatore | Coming Soon. Nessun modello o richiesta del Negozio nella navigazione attiva. |

La scelta di consegna e la vista corrente sopravvivono alla ricreazione della schermata. Offerte, Catalogo e Preferiti condividono la ricerca per marca e modello. Il testo resta in memoria, filtra soltanto i risultati caricati e non viene inviato ai server. Il Negozio legge il totale delle scorte solo se si attiva il promemoria su un preferito.

Offerte e Catalogo caricano fino a 100 risultati per pagina, senza chiamate per ogni riga. La scheda di confronto mostra al massimo 100 prezzi dello stesso modello, formato e numero di scatole. Una revisione cambiata durante il confronto chiude la scheda e ricarica la lista. Un mercato inattivo o un errore rimuove i prezzi precedenti.

## Siti dei venditori

Nella build interna 112, le righe con la freccia esterna aprono la scheda del prodotto solo su azione dell’utente. Il client verifica che il confronto live sia ancora valido, che la riga gli appartenga e che il dominio HTTPS corrisponda al negozio. Invia ad Android il solo URL tramite `ACTION_VIEW`, senza parametri di ricerca, token, dati personali o intestazioni dell’API. Il sito esterno riceve la normale visita dal dispositivo. La demo non apre link.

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

Per le letture il client Retrofit del Negozio invia `X-Firebase-AppCheck` all'origine HTTPS fissa `api.mylenses.app`, senza redirect, log HTTP o Bearer. App Check viene inizializzato alla prima lettura senza rinnovo in background. Dopo un 401 viene chiesto all'SDK un solo rinnovo forzato. Se il canale è indisponibile, il resto dell'app resta indipendente.

La variante release usa Play Integrity. Solo debug include il provider debug. Non autorizzare il client debug sul server di produzione. Non inserire segreti di debug nei sorgenti, nei log condivisi o nelle Actions.

Eseguire `./gradlew :app:testDebugUnitTest` per il repository e `./gradlew :app:connectedDebugAndroidTest` su emulatore per il client HTTP. Il campione `app/src/test/resources/store/mobile.json` proviene dalle sei risposte offline di `backend.store.endpoint` sul catalogo sintetico dei test del backend. Il test di Retrofit intercetta le richieste prima della rete.

## Novità della build 112

L’app segue la lingua del dispositivo. Per il collaudo, passare dall’italiano a una delle altre 13 lingue anche offline. Verificare che il cambio di lingua mantenga la scelta di consegna in Italia, i prezzi in euro, i preferiti e le scorte. Dopo la sincronizzazione, controllare che le curiosità senza traduzione usino il testo inglese.

## Novità della build 111

- I [clic aggregati](store-clicks.md) richiedono adesione esplicita. Il conteggio usa un POST separato con App Check, senza ripetere l’invio in caso di errore. I Preferiti sono una vista del Catalogo e non hanno un codice di provenienza separato.
- Nel confronto, **Storico prezzi** espande il grafico di un venditore senza aprirne il sito. Il prezzo riguarda la quantità confrontata, senza spedizione. L’API fornisce al massimo un prezzo per giorno UTC negli ultimi 30 giorni. Le frecce permettono di consultare i singoli valori. I giorni senza rilevazione interrompono la linea. Una sola rilevazione è indicata come tale. Se la serie manca o è malformata, la scheda del venditore rimane utilizzabile.
- [Preferiti e scorte](store-preferiti.md) rimangono sul dispositivo. Il promemoria è facoltativo e usa il totale delle lenti solo su richiesta.

Per il collaudo con la demo aprire **Aria Daily**, controllare il grafico con un intervallo mancante, il prezzo costante e la singola rilevazione. Salvare la confezione da 30 e verificare che la confezione da 90 rimanga distinta. Collegare un formato e provare il promemoria con 3 e poi con 2 lenti. Rimuovere il preferito e controllare che il promemoria scompaia.

## Prova con Google Play

1. Verificare che il codice 112 sia libero in tutti i canali e abbia il marcatore del pilota e che `GET /v2/content/curiosities` restituisca il pacchetto con ETag. Portare la revisione verificata su `main` e usare [Publish Internal](google-play.md) con quel codice.
2. Aggiornare dal canale interno sopra la 111 senza cancellare i dati. Al primo avvio offline controllare lenti, scorte, promemoria e curiosità. Riconnettersi e verificare la sincronizzazione della Home, indipendente dal Negozio.
3. Con Play Integrity e canale Android abilitato, scegliere **Consegna in Italia**. Cercare una marca in Offerte, passare a Catalogo e controllare che il filtro resti attivo. Aprire il confronto e seguire una freccia verso il sito del venditore. Tornare all’app e verificare prezzi e quantità dopo l’aggiornamento. Non copiare token nei log.
4. Verificare che i clic siano disattivati inizialmente. Aprire lo storico e controllare che il sito del venditore resti chiuso. Salvare un formato e riavviare l’app. Controllare che il preferito sia ancora presente e che il promemoria richieda una scelta esplicita.
5. In un ambiente di prova con accesso Android sospeso, controllare che un aggiornamento rimuova i prezzi e i collegamenti e che le curiosità restino disponibili.

Conservare i marcatori delle versioni dalla 109 alla 112 anche in caso di annullamento del test. Per la produzione usare un nuovo codice senza marcatore.
