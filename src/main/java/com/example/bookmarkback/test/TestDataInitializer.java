package com.example.bookmarkback.test;

import com.example.bookmarkback.book.entity.Book;
import com.example.bookmarkback.book.entity.BookLog;
import com.example.bookmarkback.book.entity.BookLogQuestion;
import com.example.bookmarkback.book.entity.BookRecord;
import com.example.bookmarkback.book.entity.LogType;
import com.example.bookmarkback.book.entity.RecordStatus;
import com.example.bookmarkback.book.repository.BookLogQuestionRepository;
import com.example.bookmarkback.book.repository.BookLogRepository;
import com.example.bookmarkback.book.repository.BookRecordRepository;
import com.example.bookmarkback.book.repository.BookRepository;
import com.example.bookmarkback.member.entity.Member;
import com.example.bookmarkback.member.repository.MemberRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Profile("dev_test")
@Component
@RequiredArgsConstructor
public class TestDataInitializer implements ApplicationRunner {

    private final MemberRepository memberRepository;
    private final BookRepository bookRepository;
    private final BookRecordRepository bookRecordRepository;
    private final BookLogRepository bookLogRepository;
    private final BookLogQuestionRepository bookLogQuestionRepository;

    private static final int  MEMBER_COUNT           = 50;
    private static final int  BOOK_COUNT             = 10_000;
    private static final int  BOOKS_PER_MEMBER       = 50;    // BookRecord 총 2,500건
    private static final int  LOGS_PER_RECORD        = 10;    // BookLog    총 25,000건
    private static final int  CHUNK_SIZE             = 1_000;

    // 추가 150명 설정
    private static final int  EXTRA_MEMBER_COUNT     = 150;
    private static final int  EXTRA_MEMBER_START     = MEMBER_COUNT + 1;                              // 51
    private static final long EXTRA_MEMBER_BOOK_START = (long) BOOKS_PER_MEMBER * MEMBER_COUNT + 1;  // 2501

    // 직접 가입한 계정 전용 설정
    private static final long MEMBER_51_ID           = 51L;
    private static final int  MEMBER_51_RECORD_COUNT = 200;   // N+1 재현: 조회 시 201 쿼리 발생
    private static final long MEMBER_51_BOOK_START   = 5001L; // 더미 멤버 사용 범위(1~2500)와 겹치지 않는 구간

    @Override
    public void run(ApplicationArguments args) {
        boolean needsMainData     = memberRepository.count() < MEMBER_COUNT;
        boolean needsExtraData    = !memberRepository.existsByEmail("testuser" + (MEMBER_COUNT + EXTRA_MEMBER_COUNT) + "@test.com");
        boolean needsMember51Data = !bookRecordRepository.existsByMemberId(MEMBER_51_ID);

        if (!needsMainData && !needsExtraData && !needsMember51Data) {
            log.info("[TestDataInitializer] 데이터가 이미 존재합니다. 건너뜁니다.");
            return;
        }

        if (needsMainData || needsExtraData) {
            String encodedPw = new BCryptPasswordEncoder().encode("Test1234!");

            if (needsMainData) {
                log.info("[TestDataInitializer] 기본 더미 데이터 생성 시작");
                long start = System.currentTimeMillis();

                List<Member> savedMembers = memberRepository.saveAll(buildMembers(encodedPw));
                log.info("  Member     {}명 완료", savedMembers.size());

                List<Book> savedBooks = saveInChunks(bookRepository, buildBooks());
                log.info("  Book     {}권 완료", savedBooks.size());

                List<BookRecord> savedRecords = saveInChunks(bookRecordRepository, buildBookRecords(savedMembers, savedBooks));
                log.info("  BookRecord {}건 완료", savedRecords.size());

                List<BookLog> savedLogs = saveInChunks(bookLogRepository, buildBookLogs(savedRecords));
                log.info("  BookLog  {}건 완료", savedLogs.size());

                saveInChunks(bookLogQuestionRepository, buildBookLogQuestions(savedLogs));
                log.info("  BookLogQuestion {}건 완료", savedLogs.size() * 2);

                log.info("[TestDataInitializer] 기본 더미 데이터 완료 ({}ms)", System.currentTimeMillis() - start);
            }

            if (needsExtraData) {
                insertExtraMembers(encodedPw);
            }
        }

        if (needsMember51Data) {
            insertDataForMember51();
        }
    }

    private void insertExtraMembers(String encodedPw) {
        log.info("[TestDataInitializer] 추가 멤버 {}~{}번 데이터 생성 시작",
                EXTRA_MEMBER_START, MEMBER_COUNT + EXTRA_MEMBER_COUNT);
        long start = System.currentTimeMillis();

        List<Member> members = new ArrayList<>(EXTRA_MEMBER_COUNT);
        for (int i = EXTRA_MEMBER_START; i <= MEMBER_COUNT + EXTRA_MEMBER_COUNT; i++) {
            members.add(new Member(
                    "testuser" + i + "@test.com",
                    encodedPw,
                    "테스트유저" + i,
                    "닉네임" + i,
                    i % 2 == 0 ? "남자" : "여자",
                    String.format("0100%07d", i),
                    LocalDate.now().minusYears(20 + i % 15),
                    null,
                    LocalDateTime.now().minusHours(i)
            ));
        }
        List<Member> savedMembers = memberRepository.saveAll(members);
        log.info("  Member {}명 완료", savedMembers.size());

        List<BookRecord> records = new ArrayList<>(EXTRA_MEMBER_COUNT * BOOKS_PER_MEMBER);
        for (int m = 0; m < savedMembers.size(); m++) {
            for (int b = 0; b < BOOKS_PER_MEMBER; b++) {
                long bookId = EXTRA_MEMBER_BOOK_START + (long) m * BOOKS_PER_MEMBER + b;
                Book book = bookRepository.getReferenceById(bookId);
                boolean isDone = (b + 1) % 5 == 0;
                records.add(new BookRecord(
                        savedMembers.get(m),
                        book,
                        isDone ? 300L : (long) (b * 13 % 290 + 10),
                        (long) ((b + 1) * 30),
                        isDone ? RecordStatus.DONE : RecordStatus.READING
                ));
            }
        }
        List<BookRecord> savedRecords = saveInChunks(bookRecordRepository, records);
        log.info("  BookRecord {}건 완료", savedRecords.size());

        List<BookLog> savedLogs = saveInChunks(bookLogRepository, buildBookLogs(savedRecords));
        log.info("  BookLog {}건 완료", savedLogs.size());

        saveInChunks(bookLogQuestionRepository, buildBookLogQuestions(savedLogs));
        log.info("  BookLogQuestion {}건 완료", savedLogs.size() * 2);

        log.info("[TestDataInitializer] 추가 멤버 완료 ({}ms)", System.currentTimeMillis() - start);
    }

    private void insertDataForMember51() {
        log.info("[TestDataInitializer] 멤버 {} 전용 데이터 생성 시작 ({}건)", MEMBER_51_ID, MEMBER_51_RECORD_COUNT);
        long start = System.currentTimeMillis();

        // getReferenceById → DB SELECT 없이 프록시만 반환, INSERT 시 FK 값으로만 사용됨
        Member member = memberRepository.getReferenceById(MEMBER_51_ID);

        List<BookRecord> records = new ArrayList<>(MEMBER_51_RECORD_COUNT);
        for (int i = 0; i < MEMBER_51_RECORD_COUNT; i++) {
            Book book = bookRepository.getReferenceById(MEMBER_51_BOOK_START + i);
            boolean isDone = i % 5 == 0;
            records.add(new BookRecord(
                    member,
                    book,
                    isDone ? 300L : (long) (i * 13 % 290 + 10),
                    (long) ((i + 1) * 30),
                    isDone ? RecordStatus.DONE : RecordStatus.READING
            ));
        }

        List<BookRecord> savedRecords = saveInChunks(bookRecordRepository, records);
        log.info("  BookRecord {}건 완료", savedRecords.size());

        List<BookLog> savedLogs = saveInChunks(bookLogRepository, buildBookLogs(savedRecords));
        log.info("  BookLog  {}건 완료", savedLogs.size());

        saveInChunks(bookLogQuestionRepository, buildBookLogQuestions(savedLogs));
        log.info("  BookLogQuestion {}건 완료", savedLogs.size() * 2);

        log.info("[TestDataInitializer] 멤버 {} 완료 ({}ms)", MEMBER_51_ID, System.currentTimeMillis() - start);
    }

    private List<Member> buildMembers(String encodedPw) {
        List<Member> list = new ArrayList<>(MEMBER_COUNT);
        for (int i = 1; i <= MEMBER_COUNT; i++) {
            list.add(new Member(
                    "testuser" + i + "@test.com",
                    encodedPw,
                    "테스트유저" + i,
                    "닉네임" + i,
                    i % 2 == 0 ? "남자" : "여자",
                    String.format("0100%07d", i),
                    LocalDate.now().minusYears(20 + i % 15),
                    null,
                    LocalDateTime.now().minusHours(i)
            ));
        }
        return list;
    }

    private List<Book> buildBooks() {
        List<Book> list = new ArrayList<>(BOOK_COUNT);
        for (int i = 1; i <= BOOK_COUNT; i++) {
            list.add(new Book(
                    "테스트 도서 " + i,
                    "저자 " + (i % 100 + 1),
                    "출판사 " + (i % 30 + 1),
                    LocalDate.of(2015, 1, 1).plusDays(i % 3650),
                    "이 책은 테스트 도서 " + i + "번입니다. 저자 " + (i % 100 + 1) + "이(가) 집필했으며 다양한 주제를 다룹니다.",
                    (long) (100 + i % 400),
                    "https://example.com/book/" + i + ".jpg",
                    String.format("%013d", i),
                    Math.round((1.0 + (i % 90) * 0.1) * 10.0) / 10.0
            ));
        }
        return list;
    }

    // SELECT 없이 메모리의 savedMembers, savedBooks 객체를 그대로 참조
    private List<BookRecord> buildBookRecords(List<Member> members, List<Book> books) {
        List<BookRecord> list = new ArrayList<>(members.size() * BOOKS_PER_MEMBER);
        for (int m = 0; m < members.size(); m++) {
            for (int b = 0; b < BOOKS_PER_MEMBER; b++) {
                int bookIndex = m * BOOKS_PER_MEMBER + b;
                if (bookIndex >= books.size())
                    break;

                Book book = books.get(bookIndex);
                boolean isDone = (b + 1) % 5 == 0;
                list.add(new BookRecord(
                        members.get(m),
                        book,
                        isDone ? book.getPage() : (long) (b * 13 % 290 + 10),
                        (long) ((b + 1) * 30),
                        isDone ? RecordStatus.DONE : RecordStatus.READING
                ));
            }
        }
        return list;
    }

    private List<BookLog> buildBookLogs(List<BookRecord> records) {
        List<BookLog> list = new ArrayList<>(records.size() * LOGS_PER_RECORD);
        for (BookRecord record : records) {
            for (int l = 1; l <= LOGS_PER_RECORD; l++) {
                list.add(new BookLog(
                        record,
                        (long) ((l - 1) * 30 + 1),
                        (long) (l * 30),
                        LocalDate.now().minusDays(LOGS_PER_RECORD - l),
                        (long) (20 + l * 5),
                        l == LOGS_PER_RECORD ? LogType.DONE : LogType.Normal
                ));
            }
        }
        return list;
    }

    private List<BookLogQuestion> buildBookLogQuestions(List<BookLog> logs) {
        List<BookLogQuestion> list = new ArrayList<>(logs.size() * 2);
        for (int i = 0; i < logs.size(); i++) {
            BookLog log = logs.get(i);
            list.add(new BookLogQuestion(log,
                    "이 챕터의 핵심 내용은 무엇인가요?",
                    "로그 " + (i + 1) + "에서 읽은 핵심 내용 요약입니다."));
            list.add(new BookLogQuestion(log,
                    "실생활에 어떻게 적용할 수 있을까요?",
                    "로그 " + (i + 1) + "의 내용을 실생활에 적용하는 방법입니다."));
        }
        return list;
    }

    // 대량 데이터를 CHUNK_SIZE 단위로 나눠서 saveAll — 한 트랜잭션이 너무 커지는 것 방지
    private <T, ID> List<T> saveInChunks(JpaRepository<T, ID> repository, List<T> entities) {
        List<T> saved = new ArrayList<>(entities.size());
        for (int i = 0; i < entities.size(); i += CHUNK_SIZE) {
            saved.addAll(repository.saveAll(
                    entities.subList(i, Math.min(i + CHUNK_SIZE, entities.size()))
            ));
        }
        return saved;
    }
}
