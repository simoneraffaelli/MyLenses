# Clic verso i venditori nel pilota Android

**Negozio → Consegna in Italia** permette di attivare e revocare il conteggio facoltativo. La scelta iniziale è disattivata ed è indipendente dalla scelta di consegna. L’app salva solo questo interruttore in un DataStore privato escluso dai backup. La demo offline non ha accesso al contatore.

Dopo che Android accetta l’apertura di una pagina verificata, l’app può inviare un singolo `POST /v1/store/clicks` a MyLenses con App Check. Il corpo contiene il mercato `IT`, il codice del negozio e la sezione di partenza (`deals` o `catalog`). Sono esclusi prodotto, URL, ricerca, scorte, gradazioni e identificativi personali. Come per le letture del Negozio, la connessione espone al server i normali metadati di rete e il token di attestazione.

L’apertura del sito rimane indipendente dal conteggio. Le richieste non hanno coda persistente, reinvii o log applicativi. Se l’utente revoca il consenso mentre App Check è in attesa, il clic viene scartato. La revoca vale per gli invii futuri.

I dati rappresentano tentativi di apertura accettati da Android per chi aderisce. Non dimostrano l’effettivo caricamento della pagina, visite uniche o acquisti. Prima della distribuzione pubblica, riesaminare informativa, dichiarazioni Play e configurazione dei log del proxy.
