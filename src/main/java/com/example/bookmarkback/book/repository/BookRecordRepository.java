package com.example.bookmarkback.book.repository;

import com.example.bookmarkback.book.entity.BookRecord;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookRecordRepository extends JpaRepository<BookRecord, Long> {
    List<BookRecord> findByMemberId(Long memberId);

    @Query("SELECT br FROM BookRecord br JOIN FETCH br.book WHERE br.member.id = :memberId")
    List<BookRecord> findByMemberIdWithBook(@Param("memberId") Long memberId);

    boolean existsByBook_IsbnAndMember_Id(String isbn, Long memberId);

    boolean existsByMemberId(Long memberId);
}
