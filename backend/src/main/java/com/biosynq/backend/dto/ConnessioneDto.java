package com.biosynq.backend.dto;

import java.time.OffsetDateTime;

// La targhetta Online / Offline della pagina della stazione:
//   { "online": true, "ultimoContatto": "2026-12-20T14:30:05Z" }
public record ConnessioneDto(
        boolean online,
        OffsetDateTime ultimoContatto   // null = la stazione non si è mai fatta sentire
) {}
