package com.biosynq.backend.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// Fa funzionare gli indirizzi del sito React quando è servito da Spring Boot.
// React ha una sola pagina vera (index.html): indirizzi come /campi o /stazione/5 esistono solo al suo interno.
// Ricaricando la pagina o aprendo un link da un'email, il browser li chiede però al server, che risponderebbe 404.
// Qui si restituisce index.html, poi è React a mostrare la pagina giusta.
// @Controller e non @RestController: il valore restituito indica una pagina, non il testo della risposta.
@Controller
public class PagineReactController {

    // Indirizzi da 1 a 3 parti (es. /campi, /stazione/5, /stazione/5/attiva):
    // - [^.]*    = nessun punto, così i file come /favicon.png vengono serviti normalmente
    // - (?!api$) = la prima parte non può essere "api": un indirizzo /api sbagliato non deve restituire la pagina HTML
    // Se si aggiunge al sito un indirizzo di 4 parti, va aggiunta una riga anche qui.
    @GetMapping({
        "/{pagina:(?!api$)[^.]*}",
        "/{pagina:(?!api$)[^.]*}/{parte2:[^.]*}",
        "/{pagina:(?!api$)[^.]*}/{parte2:[^.]*}/{parte3:[^.]*}"
    })
    public String paginaReact() {
        // forward e non redirect: l'indirizzo nel browser non cambia, e React lo legge per scegliere la pagina
        return "forward:/index.html";
    }
}
