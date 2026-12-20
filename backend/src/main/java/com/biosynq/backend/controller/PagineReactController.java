package com.biosynq.backend.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// Fa funzionare gli indirizzi del sito React quando il sito è servito da Spring Boot (su Render, vedi Dockerfile).
// Problema: React ha UNA sola pagina vera (index.html); /stazione/5, /campi, /profilo... esistono solo
// dentro React (BrowserRouter in App.jsx). Se l'utente ricarica la pagina o apre un link dall'email
// (es. /conferma?codice=...), il browser chiede quell'indirizzo a Spring, che non ha un file con quel
// nome e risponderebbe 404. Qui invece rispondiamo con index.html: React parte, legge l'indirizzo e
// mostra la pagina giusta.
// @Controller (non @RestController): il valore restituito è il nome di una "vista", non il testo della risposta.
@Controller
public class PagineReactController {

    // Gli indirizzi intercettati: da 1 a 3 pezzi (es. /campi, /stazione/5, /stazione/5/attiva),
    // la parte più lunga di App.jsx. Ogni {nome:regola} è un pezzo dell'indirizzo che deve rispettare la regola:
    // - [^.]*      = nessun punto nel pezzo: così /assets/index-abc.js, /favicon.png ecc. (che hanno
    //                l'estensione) NON passano di qui e Spring li serve come file da resources/static;
    // - (?!api$)   = il primo pezzo non può essere "api": un indirizzo /api/... sbagliato deve dare
    //                un vero 404, non la pagina HTML del sito (il frontend si aspetta JSON).
    // Gli endpoint veri (es. /api/v1/stazioni/{id}) non sono toccati: Spring sceglie sempre
    // l'indirizzo più preciso, e un pezzo scritto per intero batte un {segnaposto}.
    // "/" non serve: la pagina iniziale index.html Spring Boot la serve già da solo.
    @GetMapping({
        "/{pagina:(?!api$)[^.]*}",
        "/{pagina:(?!api$)[^.]*}/{parte2:[^.]*}",
        "/{pagina:(?!api$)[^.]*}/{parte2:[^.]*}/{parte3:[^.]*}"
    })
    public String paginaReact() {
        // "forward:" = Spring passa la richiesta, dentro il server, a /index.html (il file del sito in
        // resources/static). Non è un redirect: la barra del browser mantiene /stazione/5, ed è quello
        // che React legge per scegliere la pagina.
        return "forward:/index.html";
    }
}
