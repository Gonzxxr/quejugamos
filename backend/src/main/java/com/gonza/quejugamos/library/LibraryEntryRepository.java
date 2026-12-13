package com.gonza.quejugamos.library;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LibraryEntryRepository extends JpaRepository<LibraryEntry, LibraryEntryId> {

    List<LibraryEntry> findByUserId(Long userId);
}
