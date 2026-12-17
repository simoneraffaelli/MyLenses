# Negozio Android · dal codice 113

## Disponibilità

La scheda pubblica parte da **Prossimamente**. Il parametro booleano `store_enabled` di [Firebase Remote Config](https://console.firebase.google.com/project/my-lenses-b70bc/config/env/firebase) è inizialmente `false` sia per la condizione **Italia** (Paese/regione = Italia) sia come valore predefinito. Il Paese è stimato da Firebase tramite IP o Analytics. Viaggi, VPN e cache possono influire. La lingua del telefono non determina il mercato. Non sono richiesti GPS o una scelta manuale.

L’app verifica il parametro all’avvio e al ritorno in primo piano con un intervallo minimo di fetch di 15 minuti. Ascolta anche [gli aggiornamenti in tempo reale](https://firebase.google.com/docs/remote-config/android/get-started) in primo piano. Un errore di fetch, un timeout o un valore assente chiudono il Negozio. Con il flag spento il client non richiede il catalogo. Con il flag attivo apre il Catalogo, con consegna IT e valuta EUR. I clic sono [facoltativi](store-clicks.md) e revocabili dalle Impostazioni anche a Negozio chiuso. Il debug mostra esempi offline e non usa Remote Config, App Check o venditori reali per il Negozio.

L’API pubblica Android usa `/v2/store/` e accetta solo dati live con `publishable=true`. La distribuzione con Firebase controlla la visibilità. Il server limita le fonti pubblicabili e verifica App Check indipendentemente dal flag geografico.

## Sospensione e ripristino

Per un’emergenza usare **Attività → Accesso Android → Sospendi accesso**. Le nuove letture, le riconvalide e i clic vengono bloccati sul server. L’app chiude anche i confronti al primo errore. Con prezzi visibili effettua una nuova lettura di `markets` dopo 50 secondi e rimuove i dati dopo 60 secondi dall’ultima verifica riuscita se la risposta tarda. Il controllo si ferma uscendo dalla schermata. Anche la scadenza propria dei prezzi resta vincolante. Usare **Riattiva accesso** e poi **Riprova** sul dispositivo. Nessun cambiamento alle sincronizzazioni private o alle curiosità.

Se si vuole ripristinare **Prossimamente**, pubblicare `false` per Italia anche su Firebase. L’aggiornamento dei dispositivi dipende dalla connessione.

In **Catalogo** ogni modello compare una sola volta nella propria marca. Cerca una marca, una linea o un modello, oppure combina i filtri di marca, durata e tipo. Più marche o durate ampliano la ricerca. Se scegli sia toriche sia multifocali compaiono solo le lenti con entrambe le caratteristiche. Il testo resta in memoria e non viene inviato ai server. I modelli senza classificazione sono comunque presenti nel catalogo generale.

La ⓘ in Catalogo e Preferiti apre **Link e prezzi**. Il dettaglio confronta lo stesso formato e numero di confezioni tra venditori. **Confronta formati** ordina le combinazioni effettivamente osservate per costo a lente con spedizione, lasciando in fondo quelle con totale sconosciuto. **Solo ribassi** porta direttamente a una combinazione in calo. Il prezzo abituale riguarda il prodotto senza spedizione presso lo stesso negozio. Il server lo invia solo quando lo storico conferma il ribasso.

Il client scarica le pagine da 100 elementi della stessa revisione prima di mostrare i risultati, senza richieste per ogni riga. Una revisione cambiata durante il confronto chiude la scheda e ricarica la lista. Un mercato inattivo o un errore rimuove i prezzi precedenti. Il client può leggere anche cataloghi precedenti privi dei campi di classificazione e di prezzo abituale.

## Siti dei venditori

Nella release le righe con la freccia esterna aprono la scheda del prodotto solo su azione dell’utente. Il client verifica che il confronto live sia ancora valido, che la riga gli appartenga e che il dominio HTTPS corrisponda al negozio. Invia ad Android il solo URL tramite `ACTION_VIEW`, senza parametri di ricerca, token, dati personali o intestazioni dell’API. Il sito esterno riceve la normale visita dal dispositivo. La demo non apre link.

Quando si aggiunge un venditore al backend, verificare il dominio anche in `SellerLink.kt`. Le righe di venditori sconosciuti restano consultabili senza collegamento. Al ritorno dal sito si aggiornano i dati e si riapre il confronto se il catalogo aggiornato contiene ancora il modello e la stessa quantità.

## Lettura

Il punto di accesso è `RepositoryManager.storeRepository`. Usarlo in una coroutine limitata alla schermata. Il mercato di consegna è IT.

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

## Funzioni e collaudo offline

- I [clic aggregati](store-clicks.md) richiedono adesione esplicita. Il conteggio usa un POST separato con App Check, senza ripetere l’invio in caso di errore. I Preferiti sono una vista del Catalogo e non hanno un codice di provenienza separato.
- Nel confronto, **Storico prezzi** espande il grafico di un venditore senza aprirne il sito. Il prezzo riguarda la quantità confrontata, senza spedizione. L’API fornisce al massimo un prezzo per giorno UTC negli ultimi 30 giorni. Le frecce permettono di consultare i singoli valori. I giorni senza rilevazione interrompono la linea. Una sola rilevazione è indicata come tale. Se la serie manca o è malformata, la scheda del venditore rimane utilizzabile.
- [Preferiti e scorte](store-preferiti.md) rimangono sul dispositivo. Il promemoria è facoltativo e usa il totale delle lenti solo su richiesta.

Per il collaudo con la demo aprire **Aria Daily**, controllare il grafico con un intervallo mancante, il prezzo costante e la singola rilevazione. Salvare la confezione da 30 e verificare che la confezione da 90 rimanga distinta. Collegare un formato e provare il promemoria con 3 e poi con 2 lenti. Rimuovere il preferito e controllare che il promemoria scompaia.

## Collaudo e apertura

1. Prima della distribuzione pubblica verificare in Play Internal Testing l’aggiornamento mantenendo dati e preferiti. Usare la build release con Play Integrity. Per la prova su installazioni interne autorizzate usare una condizione temporanea per i dispositivi di test, senza alterare la condizione Italia o il valore globale. Rimuovere la condizione prima della distribuzione, senza eccezioni riservate ai revisori.
2. Con il backend aggiornato, in **Admin → Fonti** attivare **Visibilità nell’app** solo per i venditori autorizzati. La scelta è salvata anche durante il pilota e ha effetto sul canale pubblico. Al primo avvio tutti i venditori sono nascosti. **Raccolta** regola separatamente le sincronizzazioni. Se è sospesa, i prezzi del venditore restano esclusi anche quando la visibilità è attiva.
3. Tenere `store_enabled=false` durante il passaggio. Per aprire il canale pubblico impostare `ML_ANDROID_STORE=public` in Coolify e distribuire il backend. Questo chiude l’accesso Android v1 dei piloti 109–112. Le API diagnostiche v1 restano private. In **Attività → Accesso Android** verificare che le richieste siano attive. Senza venditori selezionati la v2 risponde con 503 `android_unavailable`. Le successive modifiche alla visibilità in **Fonti** non richiedono un deploy.
4. Verificare capacità, disponibilità, dominio dei venditori e allarmi. Con dati reali verificare l’interruzione durante il confronto e il ripristino. Provare revoca dei clic, scadenze, assenza di rete e cambio lingua. Sorvegliare 401, 429, 503 e latenza di `markets`.
5. Quando il servizio è pronto, lasciare il valore predefinito a `false` e pubblicare `true` solo per **Italia**. La regola include l’intero Paese. Verificare su dispositivi in Italia e all’estero. Monitorare Crashlytics e dashboard. Non serve un nuovo bundle.
