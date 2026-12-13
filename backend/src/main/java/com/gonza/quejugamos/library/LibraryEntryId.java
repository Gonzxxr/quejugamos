package com.gonza.quejugamos.library;

import java.io.Serializable;

public record LibraryEntryId(Long userId, Long gameId) implements Serializable {
}
