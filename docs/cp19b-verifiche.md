# CP19b · Riscontri Android sulla lettura progressiva

## Perimetro e riproduzione

Base Android `57652cd9b7563972535334e8929f8923286f4528` su `catalogo-v2/fase-06`,
ramo `catalogo-v2/cp-19b`. Il servizio è Store v1 e Catalogo v1 integrato in
`1f4255cfc57b43a4ae95911316f98d3bb2c61d6a`. La verifica riguarda D13,
D17, D18, D20, D21, D23, D24 e la progressione della lettura richiesta da
D27. La campagna di qualifica e il dimensionamento dei limiti spettano a CP19c.

La [guida Android](store-android.md) descrive i controlli, gli argomenti
di strumentazione, i dati trasmessi e il percorso di ritorno. Il coordinatore
ha gestito il banco locale, le build e i test su campioni sintetici.
La segnalazione storica di CP16 relativa al probabile invio della mappa R8
a Crashlytics rimane separata da queste prove. Nessuna verifica remota
dell'incidente. Configurazione del Negozio spenta fuori dal banco.

I [vettori di CP19a](../app/src/test/resources/store/store-v1.catalog.examples.json)
sono identici nei due repository. Il blob Git è
`a64e35f802f0d9fd107a0c1f86f8869fa6104541`. Il file include 40 richieste
e 65 ricerche, di cui 16 ammesse e 49 escluse. Con un campo vuoto l'app
omette il parametro `q`.

## Cronologia delle verifiche

- `1015e92` si è fermato su `:app:packageDebugResources`. La risorsa
  `shop_no_matches` era duplicata in dodici traduzioni. La correzione in
  `c7aa53c` conserva la singola voce originale con il nuovo testo per il
  catalogo intero. Il controllo XML ha trovato una voce per lingua nelle
  14 localizzazioni.
- `c7aa53c` ha superato 174 test JVM su 175. In
  `StoreRepositoryTest.serverCooldownStopsEvenConditionalReadsAndSurvivesCacheClear`
  il conteggio atteso era 22 secondi, l'osservato 23. Il test ora distingue
  la variazione dell'orologio civile dal tempo monotono trascorso.
- Le verifiche JVM intermedie hanno dato 195/195 su `e1f425a` e 196/196
  su `af51c5d`. Su quest'ultimo candidato i tre test strumentali
  `ShopPagingTest` con sorgente interna hanno avuto esito positivo.
- `a9f4b60ad454ae7ef08e5b1a63c9c0d9f1c04a13` ha superato 197 test JVM su 197.
  L'albero `app/` è `006d669b9c674af1c966303846f3df19267122fb`.
- Sullo stesso candidato Lint ha segnalato un errore `PluralsCandidate`
  per la frase inglese del limite dei marchi. In `c276faa` il numero
  identifica il valore del limite. La configurazione JSON del test
  `ShopDenialTest` viene riusata. Lint aveva inoltre riportato zero avvisi,
  un suggerimento e cinque voci filtrate dalla baseline preesistente.
  Non sono state introdotte soppressioni.
- La prima esecuzione strumentale ampia su API 37 ha registrato 81 prove
  superate, un salto e sette insuccessi. Durante l'esecuzione il banco
  ha osservato un blocco di `com.android.systemui`. La concomitanza
  non dimostra da sola la causa dei singoli insuccessi. Selezionato
  **Attendi** nel dialogo di sistema, i sette test sono stati ripetuti
  senza compilazione concorrente e sono passati tutti. L'unico salto
  riguarda `verifyIsolatedUpgrade`, riservato alla preinstallazione
  della versione 2 su un dispositivo di prova separato.

## Prima prova di coppia

Su API 37, catalogo sintetico nuovo con 500 modelli e nessun giorno
pregresso, la prova `ShopPagingTest#catalogJourney` con
`cp19bWire local500` è riuscita. Il rapporto del banco è
`android-r4b-wire01/serve-500-serve-0.json`. Le impronte SHA-256 sono le seguenti.

| Artefatto su `a9f4b60` | Impronta |
| --- | --- |
| APK debug | `9dfc70f9ecf9a4d9dbf0ea50bd07ba024537450963296915568f824474275792` |
| APK di test | `6c2aac366235229d46ed5421e294698bb65314efb5aa4223fc569ba2f8437794` |

| Osservazione | Richieste |
| --- | ---: |
| Mercato | 3 |
| Prima pagina di 25, seconda pagina di 25 dopo lo scorrimento | 2 |
| Filtri globali | 1 |
| Ricerca di una variante oltre la riga 475, un risultato | 1 |
| Ritorno alla prima pagina, 304 con validatore | 1 |
| Preferito fuori elenco, lotto da una variante | 1 |
| Dettaglio e confronto con cinque venditori | 2 |

Totale 11 GET e 117.714 byte, dieci risposte 200 e una 304.
Ricerca e lotto con `no-store` e senza ETag. La sonda conserva i
conteggi separati senza registrare il testo della ricerca né liste di ID.

Contro il servizio precedente `894a31f` la stessa app ha ricevuto
una risposta 200 dal mercato e una 400 sui prodotti. La prova
`ShopPagingTest#previousService` ha verificato il ritiro della vista
senza tentare di recuperare il catalogo con il vecchio formato.

## Verifiche sul candidato corretto

Il commit Android `c276faa0701f6b2fe97323211485b744ba5476cb` contiene
l'albero `app/` con impronta `5817b8b9c9277de428dbc7da9be2088d89eb5286`.
Le prove JVM sono passate tutte e 197. Una seconda esecuzione mirata
ha superato 86 test JVM su 86, compresi ricerca ritardata, scadenza e
revoca. Su API 37 sono stati ripetuti i dieci test di `ShopPagingTest`
e `ShopNavigationTest`. Sono passati tutti. Per le altre prove di API 37
restano gli esiti di `a9f4b60`. Il compilatore ha segnalato un
operatore `?.` superfluo nel solo test `ShopPagingTest.kt`,
riga 216. La segnalazione non impedisce l'esecuzione.

| Artefatto su `c276faa` | Impronta SHA-256 |
| --- | --- |
| APK debug | `f11fba0fc054fbf1ecccf7ae534b8ca4d8c98ed1666c5367e30b3c0e75d0ffeb` |
| APK di test | `6c2aac366235229d46ed5421e294698bb65314efb5aa4223fc569ba2f8437794` |
| Bundle privo di firma | `90a8f1fe54814c674f05bbc070cbdcc76f193d4a65451850eb1fd4a9fdb6da59` |

Il controllo di qualità ha previsto 95 attività nel grafo di build. Lint
ha restituito zero errori e zero avvisi, un suggerimento e cinque voci
filtrate dalla baseline esistente. Il suggerimento è `LintBaselineFixed`
per `NotShrinkingResources`. R8 ha completato il lavoro. Il banco
ha verificato i 971 elementi del bundle, tutti con CRC valido e senza
firme. Nessuna distribuzione.

Su API 28 sono passate 88 prove su 89 in 230,187 secondi. Anche qui
`verifyIsolatedUpgrade` richiede la versione 2 preinstallata ed è stata
saltata. Il banco ha usato Android 9 `PSR1.180720.122`, 1080 × 1920,
due core e 2 GiB di RAM, con Wi-Fi e rete dati disattivati e nessuna
rotta di rete predefinita.

La ripetizione contro CP19a ha dato nuovamente 11 GET, 117.714 byte,
dieci risposte 200 e una 304. I cinque accessi ai prodotti comprendono
la prima pagina, la continuazione dopo il gesto, la ricerca, il ritorno alla
prima pagina e il lotto mirato.
Completano la lettura tre controlli del mercato, un conteggio dei filtri,
un dettaglio e un confronto con cinque venditori. Il riepilogo `CP19B`
e il rapporto `android-r4b-wire02/serve-500-serve-0.json` concordano.
Il secondo rapporto `android-r4b-prev02/serve-500-serve-0.json` conferma
il rifiuto del servizio precedente dopo due sole richieste.

## Correzione dei tre rilievi della PR Android 56

La prima revisione indipendente di `6fcd469` ha confermato 86 test su 86
e rilevato cinque insuccessi su nove sequenze aggiuntive, riconducibili a
tre problemi. La tabella indica come riprodurli con orologio e trasporto
controllati e quale comportamento verificare dopo la correzione.

| Sequenza | Risultato da verificare |
| --- | --- |
| Con 500 risultati, cambiare il tipo ottico a 19.900 ms e sospendere il rinnovo del mercato a 20.000 ms | Il conteggio resta in attesa, senza mostrare il totale precedente. Solo il conteggio dell'ultima bozza abilita **Applica**. Annullando durante il rinnovo, il foglio rimane chiuso anche dopo la risposta |
| Chiudere il confronto a 20.001 ms con rinnovo sospeso e liberare la richiesta | La chiusura sblocca subito l'elenco. Il risultato tardivo non ripristina il confronto e non proroga la scadenza. Due tocchi su **Aggiorna** durante la stessa lettura producono un solo controllo del mercato e una sola richiesta di pagina |
| Restituire 429 con attesa di 60 secondi al conteggio dei filtri, chiudere il foglio e passare ai preferiti | L'avviso rimane visibile tra le schede. I prezzi scadono anche durante l'attesa. Alla fine del blocco si abilita **Riprova** senza avviare richieste automatiche |

Il commit `35b8103e4f803220f144a3991f24de3266dc90e3` contiene l’albero
`app/` con impronta `94969ece9801a920be3e01d69ca002d7672ea9e7`.
Aggiunge sette prove di regressione
in `ShopViewModelTest` e la prova strumentale
`ShopPagingTest#closingRateLimitedFiltersKeepsTheWaitVisibleAcrossTabs`.

| Artefatto su `35b8103` | Impronta SHA-256 |
| --- | --- |
| APK debug | `fddd18d3a0e1169befc075e2c6b9f47b09435ea11cb9218b460902b6b851334e` |
| APK di test | `6089ef8347e36c766418cc515c94907fb362460eb6cf345ed3ddb4b56150165a` |
| Bundle privo di firma | `90fc38c5e12fc2d77daca6d2a357cbbe9a9ea45208f73a4b8cfe6fe33fea9a22` |

- JVM, 204 prove superate su 204. Il primo tentativo di rieseguire le nove
  sequenze del revisore si è fermato per un errore di sintassi nel file
  locale del classpath. Corretto il file, il coordinatore ha riprodotto
  tutte le nove sequenze con esito positivo.
- Le 17 prove mirate di `ShopPagingTest`, `ShopNavigationTest` e
  `ShopAccessTest`, incluso il caso 429, sono passate tutte su API 37
  in 66,638 secondi e su API 28 in 103,481 secondi. L'avviso Kotlin per
  l'operatore `?.` superfluo è ora alla riga 248 di `ShopPagingTest.kt`.
- Lint ha restituito zero errori e zero avvisi, un suggerimento e cinque
  voci filtrate dalla baseline. Il banco ha verificato il bundle senza
  firme e i CRC di tutti i 971 elementi.

Sulla coppia con CP19a la ripetizione ha confermato 11 richieste,
117.714 byte e cinque venditori. Nessuna seconda pagina prima del gesto.
Il riscontro è nel rapporto `android-r4b-wirep07/serve-500-serve-0.json`
e nella registrazione delle 12:59:36.721 in `p07measure.log`.
Per il servizio precedente resta valida la prova diretta di `c276faa`
perché la validazione del protocollo è invariata. Su `35b8103` è stato
ripetuto `ShopPagingTest#previousService` con sorgente sintetica interna.

## Correttiva di scadenza dopo la prima prova del limite per utente

Su `e9f37ae`, il caso `r4c-limitstoken-v01` ha esaurito il limite con
28 richieste preparatorie, mercato e prima pagina. Il conteggio dei filtri
ha ricevuto 429 con attesa di 60 secondi. Dopo la chiusura del foglio
e il cambio di scheda, nessuna trasmissione durante il blocco e due
risposte 200 alla ripresa manuale. La prova è fallita sul ritiro dei prezzi.
Dall'inizio della richiesta del mercato, lo stato è diventato vuoto
a 30.002,687 ms e il disegno si è concluso a 30.069,414 ms.
Il limite era 30.000 ms. Il timer aspettava la scadenza per avviare il
ritiro e il disegno ha richiesto ulteriori 66,727 ms.

La correzione riserva al ritiro dei dati commerciali un intervallo del
controllo di scadenza, pari a 1.000 ms. Il rinnovo ordinario resta a
10 secondi dal termine. Il margine riduce la durata di visualizzazione
e può richiedere **Riprova** dopo una risposta lenta. Un blocco prolungato
del thread principale può comunque ritardare il disegno. La verifica
misura anche il disegno, con il limite originario e senza tolleranza.

- In `ShopViewModelTest` verificare prezzi presenti a 28.999 ms e assenti a
  29.000 ms su 30.000, blocco delle richieste fino a 60.000 ms e nessuna
  ripresa automatica. Verificare anche la scadenza assoluta, il rientro
  tardivo con o senza cambio di revisione e un 429 al confine del ritiro.
  Una prova chiama `StoreValidation.rejected` prima di consegnare il 409.
  La decisione sul riavvio deve usare la scadenza della vista iniziale,
  anche se il livello dati ha già cancellato i prezzi.
- Con validità residua di 1.000 ms il mercato si ferma prima dei prodotti.
  Con 1.001 ms la vista si ritira dopo 1 ms. Il controllo venditore con
  soli 500 ms residui impedisce l'apertura del link.
- In `ShopAccessTest#liveRenewalStallRemovesAnOpenComparisonAtTheFirstDeadline`
  sospendere il rinnovo e fermare l'orologio a 10 s su 11 s. Verificare
  che il confronto sparisca prima di avanzare all'undicesimo secondo.

Le prove JVM sono passate su entrambi i commit, 210 su 210 per `e631a2d`
e 211 su 211 dopo l'aggiunta del caso con 409 e vista già ritirata.

Il candidato `0f580c99bc3c6881603f2a6b4f9615ed6c318d0f` ha la cartella
`app/` con impronta Git `3c17bdc47cae4da64f99cf971a93051c8cd36d4a`.
Le impronte SHA-256 dell'APK di prova e di quello strumentale sono
`e0fac4f0e3409101687077360842ef1a9215b8df0666ebdfb2c4785be3cec6c6`
e `5605904105812d968bd2f0c17bec1a7e850c212d5e4d9adfd96c1fded7210d93`.

Le 17 prove di `ShopPagingTest`, `ShopNavigationTest` e `ShopAccessTest`
sono passate su API 37 in 63,285 s e su API 28 in 133,497 s.
Nessuna prova saltata. Rimane il precedente avviso Kotlin in
`ShopPagingTest.kt` alla riga 248. Lint ha restituito zero errori,
zero avvisi e un suggerimento. La baseline invariata esclude cinque
rilievi. Il bundle privo di firma ha 971 voci,
CRC validi e impronta SHA-256
`ac3c0b55c0c51eb0fe06b4975152e7d826818695758c29281c1e9852f23e7ab7`.

La prima ripetizione diagnostica `r4c-e09a-limitstoken-v01` ha registrato
il ritiro a 29.000,993 ms e il disegno a 29.039,320 ms, un'attesa di
60.089,873 ms e una ripresa in 332,647 ms. **Prova fallita**.
La regola JUnit di Compose ha segnalato
`AndroidComposeUiTestTimeoutException` dopo il segnale interno di completamento.
Il contenitore dell'intera prova aveva una durata massima di 60 s,
già richiesta dalla sola attesa obbligatoria di `Retry-After`.

La seconda ripetizione diagnostica, `e09b`, è riuscita sullo stesso APK.
Alla durata di esecuzione ammessa da Compose, 60 s, si sono sommati
i soli 60 s di attesa prescritti dal servizio. Restano invariati i timeout
dell'app, delle richieste e delle singole azioni. L'intero processo
ha richiesto 65.192,302 ms, di cui 5.192,302 ms oltre i 60 s obbligatori.

- Protocollo diagnostico `3a6fd2f8987f32964b804df9e44e2d1816ab8abb2d61b01562d6a9b68f411185`.
  La sonda `d09` deriva da `c02` con il solo adeguamento della durata
  della prova. SHA-256 `b582c998fad4f4c361921726a12abb816c9a6e7bbc83a1067687036f416de0ff`.
- Il limitatore ha effettuato 33 verifiche. Ha accettato le prime 30
  letture, respinto la successiva con 429 e accettato le due di recupero.
  L'app ha ricevuto nell'ordine 200, 200, 429, 200, 200. Attesa 60.087,125 ms,
  intervallo fra le trasmissioni 60.278,134 ms, recupero in 352,404 ms.
- Ritiro dello stato a 29.000,533 ms e disegno concluso a 29.038,554 ms
  su 30.000 ms. Ripetere la verifica sulla coppia integrata in CP19c
  prima di qualsiasi giudizio di capacità.

Se la correzione causa una regressione, ritirarla tramite PR verso il ramo
di fase e lasciare il Negozio disabilitato. La versione precedente presenta
il ritardo documentato sopra. Richiedere una nuova prova del ritiro prima
di abilitare la funzione. Nessun dato locale da migrare o ripristinare.

## Casi riproducibili

Le prove strumentali con sorgente interna e i test JVM completano la
prova di coppia. Simulano anche condizioni che il banco di compatibilità
con 500 varianti e un unico marchio non produce da solo.

| Prova | Riscontro atteso |
| --- | --- |
| `ShopPagingTest#globalDraftReverseScrollAndRevocationDuringAppend` | Selezione di due marchi e due tipi, ritorno oltre le cinque pagine in memoria, prezzo modificato, interruzione e revoca durante la continuazione. Preferito e scorta locali invariati |
| `ShopViewModelTest` con 0, 1, 25, 26 e 500 varianti | Una sola richiesta prodotti iniziale, anticipo di cinque righe, massimo 125 schede nella finestra, progressione fino al totale senza salti o duplicati |
| `ShopViewModelTest` con risposte ritardate | Una ricerca superata non sostituisce la successiva o il preferito richiesto separatamente, anche a parità di revisione. Il totale si riferisce all'ultima bozza |
| `ShopViewModelTest` con cambio di revisione | Ricerca e filtri attivi oltre la quinta pagina. Stessa lente dopo un cambio di prezzo e un inserimento, ripiego segnalato dopo la rimozione, nessuna rilettura delle pagine precedenti |
| `ShopViewModelTest` e `StoreRepositoryTest` con rete bloccata | Ritiro alla prima scadenza, attesa del servizio anche cambiando scheda o svuotando la cache, nessun ciclo di tentativi |
| `ShopContractTest` e `StoreModelsTest` | Controllo delle risposte v1, compreso il caso ambiguo di un vecchio 200 senza righe. Le ricerche non ammesse si fermano prima di costruire la richiesta |
| `FavoriteFormatsTest` e `ShopViewModelTest` | Selezione fuori finestra, due formati della stessa quantità distinti per UUID, un solo riavvio condiviso fra le letture in conflitto. Un secondo 409 ritira prezzi e link e richiede un'azione esplicita |

## Rischi e ritorno

Il limite di cinque pagine riguarda le schede in memoria. L'indice
delle posizioni conserva gli identificativi visitati e la cache HTTP
ha un limite separato di dodici corpi. Le prove di compatibilità
non misurano il consumo complessivo sotto carico. Una risposta vuota
richiede un controllo dei filtri per distinguere il nuovo contratto
dal precedente. Se questo controllo manca, il client non può dichiarare
che la ricerca non abbia risultati.

In caso di regressione ritirare il cambiamento Android tramite la PR di
fase, verificare nuovamente il client `57652cd9` contro CP19a e lasciare
il Negozio disabilitato. Nessuna migrazione di Room o dei preferiti e
nessun ripiego automatico sulla lettura completa.
