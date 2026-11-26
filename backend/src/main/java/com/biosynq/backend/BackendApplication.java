package com.biosynq.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
// @EnableAsync = accende in Spring i metodi @Async (eseguiti in sottofondo, in un altro thread).
// Serve a SuggerimentoService.analisiAutomatica: la stazione non deve aspettare la risposta di Gemini.
@EnableAsync
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

}
