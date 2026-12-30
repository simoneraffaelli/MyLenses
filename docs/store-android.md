# Negozio Android v1

La build di prova usa Store v1 e Catalogo v1, OpenAPI 1.0.0.
Gli [esempi condivisi](../app/src/test/resources/store/store-v1.examples.json)
corrispondono a `docs/store-v1.examples.json` nel backend. Le date sono
fisse, con un orologio coerente nelle prove.
I [nuovi esempi](../app/src/test/resources/store/store-v1.catalog.examples.json)
hanno SHA-256 `c33df5c97ffd3e9c6b2fb77918481f5b592a03a186a364ad9d0b2730949368fb`.
Contengono 40 richieste di esempio e 65 vettori di ricerca.

## Disponibilità e isolamento

La release parte da **Prossimamente**. Il solo parametro Remote Config
`store_v1_enabled` deve provenire da remoto con valore `true`. È distinto
da `store_enabled` della beta. Nessuna configurazione è stata pubblicata.
Una nuova attivazione all'avvio o al ritorno in primo piano chiude
temporaneamente la vista. L'intervallo minimo fra i fetch è di 15 minuti.
È previsto anche l'ascolto degli aggiornamenti in primo piano. Valore assente,
errore e timeout mantengono chiuso il Negozio. Il mercato è IT, la valuta EUR.

Le letture e i [clic facoltativi](store-clicks.md) usano esclusivamente
`https://api.mylenses.app/v1/store/`. Ogni richiesta invia
`X-Firebase-AppCheck` senza Bearer, redirect, log HTTP o cache su disco.
Per tutte e sette le operazioni è obbligatorio anche `X-Store-Contract: 1`.
La risposta deve confermarlo una sola volta, anche su 304 e 409.
Il vecchio pilota condivideva il prefisso. Senza conferma il client
scarta la risposta e la cache, chiude la vista dei prezzi e non riprova
con un altro protocollo.

Il client dichiara `X-MyLenses-Availability: presumed` su `markets` e su
tutte le richieste Store v1 italiane, inclusi rinnovi e clic facoltativi.
La dichiarazione indica che l'app sa distinguere le due disponibilità.
Un server Store v1 precedente può ignorarla e restituire solo `in_stock`.
Un server che supporta entrambe le viste le separa con `Vary`, revisioni
ed ETag distinti. La scelta del client è fissa per mercato e la cache
privata vive nel processo. Una risposta 304 riconvalida lo stesso corpo,
compreso il valore di `availability` di ciascuna offerta.

La release usa Play Integrity. Al primo 401 il client ritira subito prezzi
e collegamenti e svuota la cache. Consente un solo rinnovo forzato
dell'attestazione per l'intero caricamento. Se il diniego riguarda una
lettura successiva al mercato, dopo il rinnovo si verificano nuovamente
la pagina visibile e i dati puntuali ancora necessari. Un diniego ricevuto durante il confronto
resta vincolante anche se si chiude la scheda o si cambia formato.
Il catalogo richiede
`mode=catalog` e `publishable=true`. La sospensione lato server prevale
sull'abilitazione del client.

Il debug usa soltanto una demo locale. Identità e prezzi sono sintetici,
`mode=offline` e `publishable=false`. Nessun collegamento, clic, accesso
Remote Config o richiesta App Check del Negozio. I test HTTP intercettano
le richieste prima del DNS. Solo in `androidTest`, `StoreProbeWire` permette
al banco del backend di intercettare le letture con un token sintetico.
Usare solo un emulatore isolato, nessuna rete attiva e il canale locale
`adb reverse` tra `127.0.0.1:18431` e la porta omonima del banco.
Viaggiano percorso, parametri, conferma richiesta, capacità `availability`
se presente nell'header e validatore del client.
La credenziale resta sul dispositivo. Rimuovere il canale a fine prova.
Non esiste un indirizzo configurabile nella release. Il resto dell'app
e le scorte rimangono
indipendenti dalla disponibilità del catalogo.

## Attesa nel Negozio

All'apertura, al rientro in primo piano e quando si riprova dopo una sospensione
del servizio Android, si vede subito il titolo. Dopo 150 ms compaiono le sagome
dei comandi e delle schede. Se il server risponde con `android_unavailable`,
il Negozio mostra direttamente l'avviso e **Riprova**. La soglia riguarda solo
le sagome e non ritarda richieste, risultati o avvisi.

Durante una ricerca o un cambio di filtri restano visibili i comandi.
Per la paginazione l'attesa compare dal lato della pagina richiesta. Il rinnovo
in background mantiene i contenuti ancora validi. Nel dettaglio e nei preferiti
le sagome occupano solo lo spazio dei dati mancanti. Ogni gruppo espone a
TalkBack un unico indicatore di avanzamento e resta statico con animazioni
disattivate.

## Una revisione per elenco, dettaglio e confronto

`ShopViewModel` affida a `ShopRead` un singolo tentativo con stato privato.
`StoreRepository` serializza le richieste di rete. Una risposta non valida
non può completare una lista parziale.

| Lettura | Verifica |
| --- | --- |
| `markets` | Stato, revisione, mercato e valuta della vista. Prima di aprire un link specifica anche `revision` |
| `products?market=IT&view=catalog&include=prices&limit=25&revision=…` | Prima pagina vincolata al mercato. Altre pagine solo in risposta alla navigazione o al recupero del punto di lettura |
| `products` con `ids` | Fino a 25 UUID distinti, stesso ordine, assenze esplicite in `missing_ids`, nessun criterio di ricerca |
| `products` con `anchor` e `offset` | Pagina allineata contenente la variante oppure pagina valida più vicina all’offset richiesto se manca |
| `filters` con `view=catalog` e `revision` | Scelte globali, marchi per chiave opaca e conteggio della bozza |
| `products/{id}` | Stessa revisione e anagrafica, senza prezzi |
| `products/{id}/offers` | Stessa revisione, confezione e quantità. Tutte le pagine prima di scegliere il formato per UUID |
| `deals` | Supporto nel client dati, con revisione obbligatoria |

L'identità è l'UUID della variante, identico a `id`. Il modello ha un
UUID distinto nella struttura del contratto. Una scelta conserva
`format_id`, lenti per scatola e numero di scatole. Le opzioni di pari
misura restano separate. La mancanza di un punto vendita o di una
combinazione non modifica le scorte o le preferenze.

Il valore `availability=presumed` indica una vendita ordinaria per una
sola confezione, senza conferma della giacenza. L'app mostra
**Disponibilità presunta** accanto al prezzo in catalogo, nei preferiti,
nella scelta e nel confronto dei formati, nel riepilogo del miglior
totale e nella riga del venditore. La data e il colore riguardano il
prezzo. Ogni offerta presunta deve essere verde e scade al massimo
24 ore dopo la verifica originale, anche in seguito a un 304.
Se manca il costo di spedizione si mostra il solo prezzo della merce
fra i venditori. Il miglior totale richiede una spedizione nota.
La disponibilità del miglior prezzo deve coincidere
con quella della corrispondente offerta del venditore.
Per queste vendite sono esclusi collegamenti, domini autorizzati,
promozioni, storico e prezzo abituale. Valori di disponibilità
sconosciuti o mancanti rendono la risposta non valida.

Al primo ingresso ordinario la schermata chiede il mercato e una sola pagina.
Durante lo scorrimento anticipa al massimo una richiesta quando restano cinque
righe. I preferiti e il conteggio della bozza vengono richiesti separatamente
su azione dell'utente. Solo un elenco con totale zero richiede una verifica
di compatibilità sui filtri prima di mostrare l'assenza di risultati.
La finestra contiene al massimo cinque pagine, ossia 125 schede.
Un indice in memoria conserva le corrispondenze tra posizioni e UUID per
rilevare duplicati e spostamenti illegittimi anche dopo l'espulsione.
Tornando indietro l'app richiede solo la pagina precedente. La revisione,
il totale, il limite, l'offset, le identità e la continuazione sono vincolanti.

Il primo prodotto visibile identifica il punto di lettura. Il suo UUID,
l'indice e lo scostamento in pixel restano nella memoria del ViewModel.
Un nuovo insieme di criteri riparte dall'inizio. Al rinnovo la schermata
ricostruisce la finestra dalla pagina ancorata e riprende dalla lente
verificata. Se la variante è sparita segnala il ripiego. La rotazione
mantiene i criteri e il punto mentre rimane attivo lo stesso ViewModel.
Un nuovo processo riparte senza ricerca né prezzi salvati.

Un 409 o una revisione discordante interrompono il tentativo. L'app
rimuove la vista e riparte una sola volta dal mercato e dalla pagina
ancorata, anche se il conflitto nasce sul dettaglio o sul confronto.
Una selezione viene ripresa solo se i suoi identificatori e la quantità
coincidono ancora. Un secondo conflitto lascia la schermata senza prezzi
e consente **Riprova**. I codici 429 e 503 non generano nuove letture
automatiche. L'eventuale `Retry-After` vale anche svuotando la cache.

## Ricerca, filtri e dati trasmessi

La ricerca riguarda l'intero catalogo pubblicabile nel mercato. Dopo 300 ms
senza modifiche, oppure subito con Invio, il client manda il testo valido
solo a MyLenses. Il campo accetta al massimo 80 punti di codice. Con testo
vuoto o di soli spazi omette `q`. Un valore non ammesso ritira i risultati e
mostra un errore locale prima di creare `StoreSearch`. Nessun invio di una
richiesta sostitutiva. Le sigle ottiche sono riconosciute anche accanto alle
cifre e sono esclusi anche i decimali con segno e zero omesso. Il client
mantiene inoltre le esclusioni storiche `axis`, `occhio`, `diopter` e
`diopters` già presenti in Android, ora anche a contatto con le cifre.
I controlli riducono la raccolta involontaria di gradazioni. Nel campo
inserire soltanto marchi e nomi commerciali.

Il client evita cronologia e stato salvato del campo, log delle richieste,
eventi di telemetria, segnalazioni di errore contenenti il testo e cache
delle ricerche. Anche `ids` e `anchor` richiedono `no-store`. Prima di un
eventuale uso reale va confermata separatamente la politica dei log dei
servizi a monte. I dati dei [preferiti e delle scorte](store-preferiti.md)
restano distinti dai criteri della ricerca.

Le chiavi dei marchi sono quelle di `brand_options` con massimo 28 scelte.
La corrispondenza accetta una delle marche, una delle frequenze e tutti i
tipi ottici selezionati. Le durate trimestrali e annuali rientrano in
**Altro**. Il foglio distingue attesa, errore e zero risultati, conserva
le scelte rimovibili e mostra il totale globale della bozza più recente.
Annulla lascia invariati i criteri applicati. La cancellazione del lavoro
di rete e un numero progressivo bloccano le risposte delle richieste superate.

Un server precedente che rifiuta `view=catalog` chiude la vista commerciale.
Un 200 non vuoto senza `brand_key`, un lotto senza `missing_ids` o filtri
senza metadati globali vengono rifiutati. Una pagina vuota priva di righe
ha la stessa struttura nelle due modalità. Per questo caso il client richiede
`filters` sulla stessa revisione con gli stessi criteri e verifica il formato
globale e il totale zero. Il servizio precedente rifiuta il parametro esplicito.
Il client non tenta una seconda lettura con il vecchio formato.

## Cache, scadenze e sospensione

- La cache privata in RAM contiene al massimo 12 corpi con ETag.
  Mercato, dettaglio, ricerche, lotti, ancoraggi e risposte `no-store` ne sono
  esclusi. Le risposte sono sempre riconvalidate. Un 304 richiede lo
  stesso ETag inviato per la stessa richiesta e un corpo ancora valido.
  Il validatore deve essere un singolo valore esplicito tra virgolette,
  anche debole. Il carattere jolly `*` e le liste restano esclusi.
  Senza corrispondenza si prova una volta senza condizione. Un errore
  finale o un diniego svuota la cache. Nessun recupero offline dei prezzi.
- Ogni 200 e 304 richiede un solo `X-Store-Ttl-Ms` valido fino a 30.000 ms.
  L'app somma il valore al tempo monotono letto prima di avviare quella
  richiesta, includendo l'attesa dell'attestazione e del trasporto. Conserva
  il limite più vicino fra tutte le pagine e il dettaglio. Anche il corpo
  in cache scade secondo il tempo monotono, già durante una richiesta
  condizionale. Un 304 ricevuto in tempo può ridurre il limite. Aprire, cambiare
  o chiudere un formato non estende la vita dell'elenco.
- Con oltre 10 secondi residui il rinnovo inizia 10 secondi prima del
  limite e verifica nuovamente tutti i dati in uso, compresi dettaglio
  e venditori. Il mercato da solo non rinnova i prezzi.
  Se durante la richiesta si cambia scheda, si apre il confronto o lo si
  chiude, la nuova vista ripete il rinnovo. La scadenza originaria resta
  valida finché tutte le letture necessarie non sono confermate.
- La vista commerciale riserva l'ultimo secondo della validità al ritiro
  dei prezzi e dei link. Vale il termine più vicino tra orologio monotono
  e scadenza UTC, incluso il limite delle singole offerte. Se rimane al
  massimo un secondo, l'app scarta la risposta. Un timer indipendente
  svuota la vista anche con una lettura sospesa. Se manca un rinnovo
  valido, per riaprire serve un'azione esplicita. Un 429 conserva per
  intero il suo tempo di attesa anche dopo il ritiro.
  In pausa si annullano le letture e si eliminano i dati mostrati.
  Il ritorno in primo piano richiede una nuova lettura anche dal sito esterno.
- La scadenza UTC della revisione e i limiti di verde, offerta e promozione
  restano vincolanti. Un'offerta gialla è visibile fra i venditori con stato
  testuale e data. Il miglior prezzo richiede un totale verde con spedizione
  nota, anche da un solo operatore. I prezzi rossi sono esclusi. Si mostra
  l'importo merce dell'intero carrello senza riapplicare lo sconto.
  Spedizione nulla indica una stima assente, zero indica consegna gratuita.
  Lo storico mostra ultimo importo merce e minimo giornaliero nei 30 giorni
  UTC della vista. I giorni assenti interrompono la linea.

- Se una continuazione incontra un errore di trasporto, rimangono soltanto
  le righe già autorizzate fino alla loro scadenza con riprova puntuale.
  Un rifiuto 429 richiede un intervallo positivo. Un 503 non autorizza il
  trasporto a ripetere autonomamente la chiamata. Il tempo di attesa usa
  l'orologio monotono e resiste allo svuotamento della cache.

## Siti dei venditori

Al tocco la release invia `GET markets?revision=<revisione visibile>`.
Serve una risposta valida per quella stessa revisione e lo stesso mercato.
Subito prima di aprire il link, l'app ricontrolla accesso, scadenza, confronto,
venditore, variante, formato, lenti e numero di scatole. Una lettura
interrotta, la chiusura del confronto, un cambio di quantità o un diniego
impediscono la visita. Un conflitto può ricaricare il catalogo una volta.
Per visitare il sito serve sempre un nuovo tocco. La verifica può
anticipare la scadenza della scheda anche se il browser non si apre.
La visita richiede HTTPS, l'unico host esatto autorizzato in
`allowed_domains` per quella vetrina e un percorso prodotto valido.
Credenziali, porte, query, frammenti, percorsi non canonici, URL assente
o registro ambiguo disabilitano l'apertura. Android riceve il solo URL
con `ACTION_VIEW`. La normale visita resta esterna all'app.
Verificare la disponibilità della propria gradazione sul sito del venditore.
Nessuna prescrizione viene richiesta o inviata.

## Collaudo ripetibile e ritorno

1. Solo in ambiente isolato, bloccare la rete esterna anche per i processi
   figli, verificare il grafo dei task e usare le sole dipendenze in cache.
   In un collaudo precedente è stato segnalato un probabile invio della mappa
   R8 a Crashlytics. Nessuna verifica remota è parte di questo collaudo.
   Oltre allo script di isolamento verificato per la revisione, usare
   `--offline --no-daemon --no-scan --no-configuration-cache` e
   `-x :app:uploadCrashlyticsMappingFileRelease`. I controlli debug sono
   `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug` e
   `:app:assembleDebugAndroidTest`. Per
   le sole prove del Negozio selezionare `sr.app.mylenses.utils.data.store.*`
   e `sr.app.mylenses.ui.shop.*`. I test simulano anche rete lenta,
   scadenza durante la lettura, 304, diniego e conflitti ripetuti.
2. Installare il debug e il relativo APK di test solo su emulatore di prova
   isolato. Eseguire `StoreClientTest`, `ShopAccessTest`, `ShopHistoryTest`,
   `ShopNavigationTest`, `StocksSheetTest`, `FavoriteCardsTest` e
   `FavoritePreferencesTest`. Per la prova di aggiornamento usare una
   copia distinta e seguire [Preferiti e scorte](store-preferiti.md).
3. Nella demo aprire **Aria Daily** di Luma. Controllare i formati da
   30 e 90 e la scelta di due scatole da 30. Nel confronto verificare
   data, stato, invito a controllare la gradazione e assenza di collegamenti.
   Iris mostra un intervallo mancante, Corallo un prezzo costante e
   Laguna una sola osservazione gialla. Salvare la confezione da 30 e
   verificarla in **Preferiti**. Per controllare il link senza uscire dal
   banco usare `ShopViewModelTest` con apertura intercettata, prima valida
   e poi negata. `ShopAccessTest` disattiva il negozio durante il confronto.
   Controllare che Home e le quantità personali siano ancora accessibili.
   Tornare in primo piano e verificare
   che il confronto precedente sia stato rimosso. `ShopAccessTest`
   ripete il ritorno con diniego, il recupero dopo il secondo conflitto e
   la rimozione delle schede durante un rinnovo bloccato.
4. Eseguire `sr.app.mylenses.ui.shop.ShopPagingTest` senza argomenti per
   il campione sintetico interno. La prova
   `presumedAvailabilityFollowsThePriceThroughCatalogFavoritesAndComparison`
   controlla la dicitura dopo il cambio di revisione in catalogo, preferiti,
   miglior totale e venditore. La suite copre 500 varianti, due marchi,
   due tipi ottici, la lettura inversa, un prezzo modificato, l'interruzione
   della rete e la revoca durante la continuazione. I controlli locali su
   preferito e scorta usano oggetti di prova senza scritture.
5. Con il servizio paginato e il solo relay di laboratorio su 18431 eseguire
   `ShopPagingTest#catalogJourney` aggiungendo `-e shopWire local500`.
   Senza l'argomento il test rimane sul campione interno. L'orologio è
   quello di sistema, salvo `-e shopEpoch` in millisecondi UTC. Con
   `tools.catalog_seed` su 500 modelli, due confezioni e cinque venditori,
   controllare la prima pagina di 25, la continuazione dopo il gesto, le
   scelte globali e una ricerca della variante oltre la riga 475. Verificare
   la stessa variante come preferita fuori elenco e il confronto con cinque
   negozi. La riga `ShopPaging` riporta tempi, conteggi, offset e codici senza
   testo o identificativi. È una prova di compatibilità. La qualifica
   prestazionale richiede un collaudo sotto carico con la stessa build.
6. Con un profilo sintetico distinto sulla base backend `894a31f`, eseguire
   `ShopPagingTest#previousService` con `-e shopWire previous`. Sono attesi
   il mercato 200 e un solo rifiuto 400 sui prodotti. La schermata deve
   restare priva di prezzi. Il test JVM `ShopContractTest` simula anche
   una risposta 200 con formato precedente e una pagina vuota ambigua.
7. Per il ritorno disabilitare il negozio e ripristinare la build
   precedente compatibile con il suo spazio dati senza cancellare i dati
   globali. Controllare i vecchi preferiti collegati e le quantità personali.
   Lasciare `store_v1_enabled` disabilitato. Nessuna pubblicazione o attivazione reale
   è parte di questa prova.

## Versioni indipendenti ed eccezioni conservate

Il nome del DataStore dei [preferiti](store-preferiti.md) identifica lo
schema locale e rimane separato dalla beta. La fixture `mobile.json`
riproduce il rifiuto del vecchio pilota. I contrassegni storici
`release-notes/*/store-pilot.md` proteggono la distribuzione.
La versione dell'app, Room, il contratto editoriale `/v2/content/curiosities`,
l'API Android Publisher negli script Play e i nomi dei rami Git seguono
ciascuno la propria numerazione. Nessuna modifica alle scorte, ai backup,
alle impostazioni, alla firma o ai flussi di pubblicazione.
