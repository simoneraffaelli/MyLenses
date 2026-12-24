# Clic verso i venditori nel Negozio Android

**Impostazioni** permette di attivare e revocare il conteggio facoltativo. La scelta iniziale è disattivata e resta revocabile anche quando il Negozio è sospeso. L’app salva solo questo interruttore in un DataStore privato escluso dai backup. La demo offline non ha accesso al contatore.

Al tocco la lettura `GET /v1/store/markets?revision=<revisione>` deve confermare il mercato attivo e la stessa revisione, anche con conteggio disattivato. In caso di errore o cambio di selezione l'app annulla la visita.

Dopo che Android accetta l’apertura di una pagina verificata, l’app può inviare un singolo `POST /v1/store/clicks` a MyLenses con App Check e `X-Store-Contract: 1`. Il client accetta solo un 200 con conferma univoca dello stesso contratto e campo JSON `ok` booleano vero. Il corpo contiene il mercato `IT`, l’UUID della vetrina, la revisione attualmente verificata e la sezione di partenza (`catalog` anche dai preferiti). Il server controlla che la revisione e il collegamento siano ancora autorizzati. Sono esclusi prodotto, URL, ricerca, scorte, gradazioni e identificativi personali. Come per le letture del Negozio, la connessione espone al server i normali metadati di rete e il token di attestazione.

L’apertura del sito rimane indipendente dal conteggio. Un errore di rete o di conteggio non interrompe la consultazione. Una risposta senza conferma univoca di Store v1 indica invece un protocollo incompatibile. L’app ritira i prodotti, le offerte, i collegamenti e la cache della vista interessata. Una risposta tardiva non può chiudere una vista già ricaricata, anche a parità di revisione. Le richieste non hanno coda persistente, reinvii o log applicativi. Se l’utente revoca il consenso mentre App Check è in attesa, il clic viene scartato. La revoca vale per gli invii futuri.

I dati rappresentano tentativi di apertura accettati da Android per chi aderisce. Non dimostrano l’effettivo caricamento della pagina, visite uniche o acquisti. Prima della distribuzione pubblica, riesaminare informativa, dichiarazioni Play e configurazione dei log del proxy.
