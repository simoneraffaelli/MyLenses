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

## Correttiva di Retry-After durante la ricerca

La prova intensa `r4c-intense-v40` ha fermato la campagna CP19c prima
della matrice a 500. Il backend era `38daba2341c8aa864865602b9bdbfe10c44aecb0`,
il banco `946aa96aba964028ed17a06afd4285fd34a1297b`, l'app b09 coincideva
con `5b043576dc2f126236fe8cd369ab88104a581cf6`. Si è usata c13, la sonda
per la sola prova intensa. Le altre otto sessioni sulla stessa coppia
avevano superato i controlli.

### Prima evidenza e causa

Dopo 12 cambi di filtro e 12 digitazioni iniziate, il server ha restituito
19 risposte 200, 11 risposte 304 e due 429 su `markets`. Gli ingressi
dei due rifiuti erano a 914,182485025 s e 914,486238179 s sullo stesso
orologio monotono del server, distanti **303,753 ms**. Entrambe le risposte
confermavano il contratto v1 e indicavano 60 secondi di attesa. Il dispositivo
ha registrato 32 richieste, quattro cancellazioni e infine `RATE_LIMITED`.
La verifica del singolo 429 è fallita in `CatalogProbe.kt` alla riga 1062.
I due dinieghi erano già presenti prima del controllo di cambio scheda.

L'ultimo intervallo fra due caratteri era di 427,679 ms, superiore
all'attesa di ricerca di 300 ms. L'inserimento successivo può annullare una
lettura già partita. Il canale registra l'arrivo della risposta anche
quando Retrofit ne annulla la consegna. Per un trasporto che restituisce
comunque una risposta, il precedente `ensureActive` nel repository poteva
interrompere la lettura prima di registrare il blocco. Le tracce del
dispositivo non distinguono i due punti. Il laboratorio ha riprodotto
il difetto in entrambi.

| File della prova negativa | SHA-256 |
| --- | --- |
| Server | `9f93eab723479a3b9f29a4bfbc010d422a1f03c3aaafe15f4f537a133d336934` |
| Dispositivo | `157b06bbc7b8d27f684bb8023d519594d8fcf0952edd07f6110ee13a4a6aee7f` |
| Log della sonda | `924d397b0bcc97baf818b45129ed8ab5f185904fbe2380f1458f63792bb23da2` |

### Perimetro e controlli

Il ramo `catalogo-v2/cp-19b-retry` interviene su `StoreClient`,
`StoreRepository` e `StoreRetry`. L'attesa appartiene alla sessione
del repository. Il primo controllo avviene al ritorno della chiamata
OkHttp, prima della consegna a Retrofit. Il secondo precede la verifica
di cancellazione sul risultato diretto. Solo il contratto confermato
con codice 429 o 503 e un intervallo positivo autorizza il blocco.
L'istante di ricezione è locale e monotono. La risposta completa riusa
quell'istante. Si espone il residuo in secondi, arrotondato per eccesso,
oppure nessuna attesa se è già scaduta. Il diniego rimane tale.

Per un 503 si riconosce il motivo specifico anche a chiamata annullata
se il corpo completo, di lunghezza nota entro 1.024 byte, è già nel buffer.
In caso contrario si conserva il diniego di servizio e si precisa il motivo
alla consegna del corpo. L'osservatore non attende nuovi byte. La cache si
invalida sotto il mutex esistente. Svuotarla non rimuove il blocco.
L'annullamento effettivo della chiamata resta attivo. Le risposte superate
non aggiungono prezzi, validatori o risultati alla vista corrente.

Il primo codice `8ae6ca7` era ancora esposto alla ripartenza dell'intervallo
in interfaccia se il corpo arrivava oltre la scadenza. La correzione è
inclusa nel candidato con test `e1e8054c60dd529b150100b884bacd5bbf10d1d1`.
Il profilo R4, le cadenze, la sonda intensa e i 18 campioni per classe
rimangono invariati. Nessun cambio a filtri, prezzi, preferiti, backend,
schema, timeout o impostazioni remote.

### Prove riproducibili

La classe JVM `StoreRetryTest` contiene sette regressioni. I due trasporti
controllati riportano 429 e 503 durante la cancellazione. Il test Retrofit
osserva la chiamata effettivamente annullata e il rilascio del mutex
prima di restituire la risposta. Si verificano anche contratto mancante
o errato, intervallo non valido, codice diverso, azzeramento della cache,
corpo a 1.100 ms e a 2.000 ms su un'attesa di due secondi.

Un laboratorio separato ha usato il medesimo bytecode di prova con i
due candidati e rete bloccata. La prima lettura del classpath con
`javap` non accettava il file di argomenti. La prima compilazione della
classe diagnostica con `javac` non è partita per un classpath suddiviso
su tre righe. Sono conservati tentativo e correzione. La classe è stata
compilata una sola volta sui bytecode b09. L'inizializzazione JVM di
OkHttp ha segnalato in entrambe le esecuzioni che `Log.isLoggable` non
era simulato. Tutti e quattro i casi sono arrivati alle asserzioni.

| Prova su risposta 429 con attesa di 60 s | b09 | b10 |
| --- | --- | --- |
| Risposta diretta senza annullamento | 1 invio | 1 invio |
| Risposta diretta con annullamento | 2 invii, fallita | 1 invio |
| Retrofit senza annullamento | 1 invio | 1 invio |
| Retrofit con annullamento | 2 invii, fallita | 1 invio |

A +304 ms si contano invii e acquisizioni del token. Nei casi positivi
anche a +59.999 ms l'invio resta uno. Una richiesta esplicita a +60.000 ms
raggiunge il trasporto. Esito b09 di 2/4 in 0,757 s con due fallimenti,
b10 di 4/4 in 0,941 s, senza salti. SHA-256 della classe
`20d8cf019e2bc84594d740de526c8157c05447d03849edeaf6ed8fe4900026d4`.

| Candidato b10 | Riscontro |
| --- | --- |
| Albero `app/` | `850b15dc204c07d8d7edb59ef926fe39a2c4a2e3` |
| APK applicativo | `41464ef07c268efd9bab64f845170171ef6c5b8ac0763afac90642ef1631c6c8` |
| APK strumentale originale | `5605904105812d968bd2f0c17bec1a7e850c212d5e4d9adfd96c1fded7210d93`, invariato |
| JVM | 218/218 |
| API 37 | 26/26 in 60,777 s, `p10scope` |
| API 28 | 26/26 in 100,152 s, `p10lscope` |
| Lint debug | 0 errori, 0 avvisi, 1 suggerimento e 5 esclusi dalla baseline esistente |
| Bundle R8 non firmato | 971 voci con CRC verificati, SHA-256 `5a9238b41e2ebb787d80ce59bb14964b7a00c35370524fb20a0d323974f9203f` |

Il coordinatore ha eseguito Gradle offline con Crashlytics escluso e
nessun invio. Nel grafo debug 96 attività, 84 eseguite. Nel grafo di
qualità 95 attività, 88 eseguite. Rimane il precedente avviso Kotlin
in `ShopPagingTest.kt` alla riga 248. Le due verifiche mirate su
emulatore hanno eseguito `ShopPagingTest`, `ShopNavigationTest`,
`ShopAccessTest` e `StoreClientTest`, senza errori, fallimenti o salti.

### Riesame bloccante della PR 58 e correzione b11

Il riesame della testa `6bbe52ee74280ce2f8cb72f2b77a1232848ac5f1`
ha introdotto 17 casi concorrenti. Su b10 ne sono passati otto e nove
sono falliti, sia nelle esecuzioni per classe che nella ripetizione
complessiva in 0,798 s. Restano distinti dai quattro casi originali.

| Caso | b10 | b11 |
| --- | --- | --- |
| `Race58`, filtri e blocco Android | 3/6 | 6/6 |
| `RaceCatalog`, pagina con prezzi e blocco di attestazione | 3/7 | 7/7 |
| `RaceCache`, convalida 304 e nuovo tentativo a scadenza | 2/4 | 4/4 |
| `RetryB09`, primo riproduttore | 4/4 | 4/4 |

1. Annullata la prima chiamata, una seconda lettura poteva arrivare al
   controllo dell'orologio dopo la decodifica. Un 429 o 503 della prima
   chiamata, ricevuto in quel momento, lasciava passare prezzi nuovi o
   riconvalidati. Ora la decisione finale sulla cache verifica i dinieghi
   intervenuti durante la lettura, nella stessa sezione sincronizzata che
   ne registra l'arrivo. La consegna ricontrolla anche il tempo trascorso
   nel rientro dalla continuazione I/O. Decodifica, rete e lettura
   dell'orologio civile restano fuori dalla sezione sincronizzata.
2. Un 429 sovrapposto a un 503 poteva consentire il mantenimento dei
   prezzi e nascondere la causa del ritiro. Ora il termine del blocco è
   il maggiore dei due. Per la causa prevale il diniego che impone il
   ritiro. La disattivazione Android ha precedenza sul diniego di
   attestazione, poi sull'indisponibilità generica del catalogo. Il
   solo 429 può mantenere esclusivamente dati precedenti ancora validi
   nelle letture supplementari. Nessun caso aggiunge una nuova pagina.

Il candidato `5e81bf3f1f72829c3333503255733cca416752cb` aggiunge tre test
a `StoreRetryTest` con 18 combinazioni di stato, esito e durata, inclusi
gli intervalli uguali e i due ordini di arrivo. La ripetizione separata
sui bytecode JVM, con le quattro classi originali senza ricompilarle, ha
superato 21 casi in 1,180 s con codice di uscita zero. Si è ripresentato
l'avviso di OkHttp su `Log.isLoggable`. Le risposte 503 hanno ritirato
la vista una volta, i soli 429 non hanno ritirato le righe valide. Nessuna
trasmissione aggiuntiva durante l'attesa e nessun riuso del validatore
dopo il ritiro.

| Riscontro b11 | Valore |
| --- | --- |
| Albero `app/` | `529b5287f226f10a06edaac396962749a08f33ee` |
| APK applicativo | `bfb4d08e0c23e2306775fa0c537b973a578bb8f8d81e4413112776495b5bb3cb` |
| APK strumentale | Identico a b10 |
| JVM | 221/221 |
| `ShopPagingTest` e `StoreClientTest` su API 37 | 13/13 in 25,567 s |
| Stesse due classi su API 28 | 13/13 in 38,457 s |
| Log del riesame su b10 | `d9a477891c8c18af2b06a66a2cf4f595ab9d42e54a0e6a95e5b4c79025f53af5` |
| Log dei 21 casi su b11 | `85fa50f6e8ff4f805ba7272a7fb607e03f14fa6ec75d351ee89e9713ca8dca87` |

Le verifiche mirate sui due emulatori non hanno avuto salti, errori o
fallimenti. Lint b11 ha rilevato zero errori e zero avvisi, un suggerimento
e cinque esclusioni dalla baseline. Il bundle R8 non firmato ha 971 voci
con CRC verificati e SHA-256
`11561e8bd2966db9a0ce2a88d4c972431ea75c5bad212f7e52e9ca00631497b8`.

### Secondo riesame e correzione della consegna b12

Su `63cea604c7efdcbc28808349cf266ff1b735dc08` il revisore ha confermato
i 21 casi precedenti e chiuso il rilievo su cache e prezzi. Tre dei sette nuovi casi
sono falliti e il secondo rilievo è rimasto aperto. Il controllo finale
consultava il blocco aggiornato, ma restituiva il 503 già pronto con il
tempo e il motivo precedenti. I casi sospendono la consegna al chiamante
dopo il ritiro. Nel frattempo arriva la risposta della chiamata annullata.

| Esito già pronto | Diniego sopraggiunto | Errore b11 | Consegna b12 |
| --- | --- | --- | --- |
| Attestazione 503 di 2 s | 429 di 60 s | Attestazione per 2 s | Attestazione per 60 s |
| Attestazione 503 di 2 s | Sospensione Android 503 di 60 s | Attestazione per 2 s | Sospensione Android per 60 s |
| Attestazione 503 di 2 s | 429 di 2 s, entrambi scaduti | Altri 2 s | Attestazione senza ulteriore attesa |

La correzione in `StoreRepository.load` mantiene il motivo prevalente e
legge il residuo alla consegna. Per un 503 già elaborato non ripete il
ritiro. Un 503 senza attesa propria mantiene la sua gravità se nel
frattempo arriva un diniego meno restrittivo con un nuovo termine. Se
un blocco preesistente scade prima della consegna, senza altre risposte,
il risultato conserva il rifiuto e non riavvia l'attesa.

Tre test in `StoreRetryTest` coprono otto combinazioni, compresa la
consegna a 1.100 ms con 59 s residui su 60. Il laboratorio ha ripetuto
i 28 casi separati sul bytecode di b12 con rete bloccata e senza
ricompilare le sei classi di prova. Esito 28/28 in 1,500 s, codice di
uscita zero. Rimane il precedente messaggio OkHttp su `Log.isLoggable`.

| Casi | b11 | b12 |
| --- | --- | --- |
| `RetryB09` | 4/4 | 4/4 |
| `Race58`, `RaceCatalog`, `RaceCache` | 17/17 | 17/17 |
| `RaceDelivery` | 3/4 | 4/4 |
| `RaceDeliveryExtra` | 1/3 | 3/3 |

| Riscontro b12 | Valore |
| --- | --- |
| Commit del codice | `62d76c975e399109de98956461d629f5695c163d` |
| Albero `app/` | `31ea87f6eed47432610ba54104bf608c5c3aacd0` |
| APK applicativo | `7133bd28857dd45a1d5e5168ada60e4f7fd79ff6e6902cbcde51b342418f45ac` |
| APK strumentale | Identico a b11 |
| JVM | 224/224 |
| Log `RaceDelivery` su b11 | `f04a03e316501b395620cc9732277ba3ad401f8bf00506cc48be3e215cf9a252` |
| Log `RaceDeliveryExtra` su b11 | `9cec61cde1424a6b6990335f6b8593fe24048e56d70cb009cf2912966fb7ced7` |
| Log dei 28 casi su b12 | `59e8aaa31f193c7eac65153c49d64a5e93ffabed43d8aba3e24319a89fe48744` |
| Verifica mirata API 37 | 5/5 in 17,476 s, `p12scope-37-test.log` |
| Verifica mirata API 28 | 5/5 in 22,549 s, `p12l2scope-28-test.log` |

Su API 28 il primo controllo preliminare ha rilevato una porta locale
occupata prima della creazione dell'emulatore e dell'avvio dei test.
Dopo la verifica della disponibilità della porta si è svolta una sola
esecuzione. Entrambe le prove mirate sono terminate senza salti, errori
o fallimenti. Lint e R8 di b12 erano in corso alla chiusura del rapporto.
Il coordinatore registra i risultati definitivi nella PR e nel registro.

### Limiti e ritorno

Una richiesta già trasmessa prima della ricezione del diniego può essere
in volo. L'app non può applicare un intervallo che il trasporto non ha
ricevuto. Il blocco è in memoria per la sessione. Le prove locali
documentano il comportamento del client con dati sintetici. La qualifica
della coppia richiede le prove dipendenti dalla nuova app in CP19c dopo
l'integrazione. Il servizio resta disabilitato fuori dal laboratorio.

In caso di regressione lasciare il Negozio disabilitato e ritirare
la modifica tramite PR verso la fase Android. Il ripristino del client
precedente reintroduce il caso negativo sopra descritto. Non occorre
migrare dati o cambiare il servizio. Mantenere separata la segnalazione
storica di CP16 senza ripetere alcun invio.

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

## Conteggio durante un tocco nei filtri

Con b13 su API 37 la sessione intensa s40h si è fermata sulla bozza dopo
sette richieste di conteggio. Sul campione locale di 500 varianti la
diagnostica `cdif1` ha misurato un controllo alto 84 px e il centro a
1.227 → 1.138 → 1.227 px. Il secondo tocco alla posizione precedente si
perdeva se il conteggio arrivava prima della pressione o tra pressione e
rilascio. Con la risposta trattenuta fino al rilascio, il secondo tocco
deselezionava il tipo e annullava la richiesta precedente.

La modale riserva l'altezza dei testi localizzati alla larghezza disponibile.
Solo il messaggio corrente viene mostrato e letto. La prova strumentale
`ShopPagingTest#filterCountKeepsChipUnderFinger` consegna il conteggio fra
`DOWN` e `UP` e richiede posizione stabile e deselezione con un solo gesto.
La prova sulla correzione e la verifica della coppia restano da eseguire.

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
