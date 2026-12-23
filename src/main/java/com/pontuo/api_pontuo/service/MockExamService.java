package com.pontuo.api_pontuo.service;

import com.pontuo.api_pontuo.dto.PerformanceItemResponseDTO;
import com.pontuo.api_pontuo.entity.AnswerOption;
import com.pontuo.api_pontuo.entity.MockExam;
import com.pontuo.api_pontuo.entity.MockExamHasQuestion;
import com.pontuo.api_pontuo.entity.QuestionImage;
import com.pontuo.api_pontuo.entity.User;
import com.pontuo.api_pontuo.repository.AnswerOptionRepository;
import com.pontuo.api_pontuo.repository.LikePattern;
import com.pontuo.api_pontuo.repository.MockExamHasQuestionRepository;
import com.pontuo.api_pontuo.repository.MockExamRepository;
import com.pontuo.api_pontuo.repository.QuestionImageRepository;
import com.pontuo.api_pontuo.repository.UserRepository;
import com.pontuo.api_pontuo.security.CurrentUser;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Ciclo de vida do simulado: criado, iniciado (start) e finalizado (finish).
 * Na finalização o servidor corrige, grava os totais e trava o simulado — daí
 * em diante nem ele nem as respostas mudam, o que mantém o histórico de
 * desempenho estável. Excluir continua permitido.
 *
 * <p>O estudante só acessa os próprios simulados; o administrador, todos.
 */
@Service
public class MockExamService {

    private final MockExamRepository repository;
    private final UserRepository userRepository;
    private final MockExamHasQuestionRepository linkRepository;
    private final AnswerOptionRepository answerOptionRepository;
    private final QuestionImageRepository questionImageRepository;
    private final CurrentUser currentUser;

    public MockExamService(MockExamRepository repository,
                           UserRepository userRepository,
                           MockExamHasQuestionRepository linkRepository,
                           AnswerOptionRepository answerOptionRepository,
                           QuestionImageRepository questionImageRepository,
                           CurrentUser currentUser) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.linkRepository = linkRepository;
        this.answerOptionRepository = answerOptionRepository;
        this.questionImageRepository = questionImageRepository;
        this.currentUser = currentUser;
    }

    /** O administrador vê todos os simulados; o estudante, só os dele. */
    public Page<MockExam> findAll(String search, Pageable pageable) {
        if (currentUser.isAdministrador()) {
            return repository.search(null, LikePattern.contains(search), pageable);
        }
        return repository.search(currentUser.get().getId(), LikePattern.contains(search), pageable);
    }

    public Page<MockExam> findByUserId(Long userId, String search, Pageable pageable) {
        User user = findUser(userId);
        currentUser.checkAccess(user);
        return repository.search(userId, LikePattern.contains(search), pageable);
    }

    public Optional<MockExam> findById(Long id) {
        Optional<MockExam> mockExam = repository.findById(id);
        mockExam.ifPresent(found -> currentUser.checkAccess(found.getUser()));
        return mockExam;
    }

    public MockExam create(MockExam mockExam, Long userId) {
        mockExam.setUser(resolveOwner(userId));
        return repository.save(mockExam);
    }

    public MockExam update(Long id, MockExam updated, Long userId) {
        MockExam existing = findAccessible(id);
        checkNotFinished(existing);
        if (existing.isExpiredAt(LocalDateTime.now())) {
            throw new IllegalArgumentException("prazo do simulado encerrado: id=" + id);
        }
        if (existing.isStarted() && updated.getMaxTime() != existing.getMaxTime()) {
            throw new IllegalArgumentException("maxTime não pode ser alterado após o início: id=" + id);
        }

        long linked = linkRepository.countByMockExamId(id);
        if (updated.getNumQuestions() < linked) {
            throw new IllegalArgumentException(
                    "numQuestions não pode ser menor que as questões já vinculadas: " + linked);
        }
        if (existing.isExpiredAt(LocalDateTime.now())) {
            throw new IllegalArgumentException("prazo do simulado encerrado: id=" + id);
        }

        existing.setName(updated.getName());
        existing.setNumQuestions(updated.getNumQuestions());
        existing.setMaxTime(updated.getMaxTime());
        if (userId != null) {
            existing.setUser(resolveOwner(userId));
        }
        return repository.save(existing);
    }

    /**
     * O banco apagaria os vínculos em cascata, mas removê-los pela JPA evita
     * que instâncias já carregadas na sessão apontem para um simulado apagado.
     */
    @Transactional
    public void delete(Long id) {
        MockExam existing = findAccessible(id);
        linkRepository.deleteAll(linkRepository.findByMockExamId(id));
        repository.delete(existing);
    }

    public MockExam start(Long id) {
        MockExam mockExam = findAccessible(id);
        if (mockExam.isStarted()) {
            throw new IllegalArgumentException("simulado já iniciado: id=" + id);
        }
        LocalDateTime now = LocalDateTime.now();
        checkNoneInProgress(mockExam.getUser().getId(), now);
        mockExam.setStartedAt(now);
        return repository.save(mockExam);
    }

    /**
     * Corrige e trava o simulado. O aproveitamento é acertos / numQuestions:
     * questão em branco, ou que nem chegou a ser vinculada, conta como erro.
     */
    @Transactional
    public MockExam finish(Long id) {
        MockExam mockExam = findAccessible(id);
        if (!mockExam.isStarted()) {
            throw new IllegalArgumentException("simulado ainda não foi iniciado: id=" + id);
        }
        checkNotFinished(mockExam);

        List<MockExamHasQuestion> links = linkRepository.findByMockExamId(id);
        long answered = links.stream().filter(link -> link.getAnswerOption() != null).count();
        long correct = links.stream().filter(link -> Boolean.TRUE.equals(link.getIsCorrect())).count();

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deadline = mockExam.getStartedAt().plusMinutes(mockExam.getMaxTime());
        mockExam.setFinishedAt(now.isAfter(deadline) ? deadline : now);
        mockExam.setAnsweredCount((short) answered);
        mockExam.setCorrectCount((short) correct);
        mockExam.setAccuracy(Accuracy.of(correct, mockExam.getNumQuestions()));
        return repository.save(mockExam);
    }

    /**
     * Aproveitamento por matéria do simulado, calculado dos vínculos com a
     * mesma regra de matéria da análise de desempenho. Vazio enquanto o
     * simulado não foi finalizado: antes disso não há boletim.
     */
    public List<PerformanceItemResponseDTO> findSubjectResults(Long id) {
        MockExam mockExam = findAccessible(id);
        if (!mockExam.isFinished()) {
            return List.of();
        }
        return PerformanceService.toItems(linkRepository.performanceBySubjectOfMockExam(id));
    }

    /**
     * Revisão do simulado: cada questão, na ordem da prova, com a resposta do
     * estudante, todas as alternativas e as imagens. Antes da finalização é
     * recusada, senão entregaria o gabarito com a prova em andamento.
     *
     * <p>Alternativas e imagens vêm em duas consultas para o simulado inteiro,
     * pelo mesmo motivo do sorteio: uma consulta por questão não escala.
     */
    public List<ReviewedQuestion> findReview(Long id) {
        MockExam mockExam = findAccessible(id);
        if (!mockExam.isFinished()) {
            throw new IllegalArgumentException("simulado ainda não foi finalizado: id=" + id);
        }

        List<MockExamHasQuestion> links = linkRepository.findByMockExamId(id);
        if (links.isEmpty()) {
            return List.of();
        }
        List<Long> questionIds = links.stream().map(link -> link.getQuestion().getId()).toList();
        Map<Long, List<AnswerOption>> optionsByQuestion = answerOptionRepository
                .findByQuestionIdIn(questionIds).stream()
                .collect(Collectors.groupingBy(option -> option.getQuestion().getId()));
        Map<Long, List<QuestionImage>> imagesByQuestion = questionImageRepository
                .findByQuestionIdIn(questionIds).stream()
                .collect(Collectors.groupingBy(image -> image.getQuestion().getId()));

        return links.stream()
                .map(link -> new ReviewedQuestion(
                        link,
                        optionsByQuestion.getOrDefault(link.getQuestion().getId(), List.of()),
                        imagesByQuestion.getOrDefault(link.getQuestion().getId(), List.of())))
                .toList();
    }

    private MockExam findAccessible(Long id) {
        MockExam mockExam = repository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException(
                        "MockExam não encontrado: id=" + id));
        currentUser.checkAccess(mockExam.getUser());
        return mockExam;
    }

    private void checkNotFinished(MockExam mockExam) {
        if (mockExam.isFinished()) {
            throw new IllegalArgumentException(
                    "simulado já finalizado não pode ser alterado: id=" + mockExam.getId());
        }
    }

    // A revisão de outro simulado com as mesmas questões entregaria o gabarito deste durante a prova.
    private void checkNoneInProgress(Long userId, LocalDateTime now) {
        repository.findByUserIdAndStartedAtIsNotNullAndFinishedAtIsNull(userId).stream()
                .filter(other -> !other.isExpiredAt(now))
                .findFirst()
                .ifPresent(other -> {
                    throw new IllegalArgumentException(
                            "finalize o simulado em andamento antes de iniciar outro: id=" + other.getId());
                });
    }

    /**
     * Sem userId, o dono é quem fez a requisição. Só o administrador cria ou
     * transfere simulado para outra pessoa.
     */
    private User resolveOwner(Long userId) {
        if (currentUser.isAdministrador()) {
            return userId == null ? currentUser.get() : findUser(userId);
        }
        User me = currentUser.get();
        if (userId != null && !userId.equals(me.getId())) {
            throw new AccessDeniedException(
                    "Acesso negado: o estudante só cria simulados para si mesmo.");
        }
        return me;
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "User não encontrado: id=" + userId));
    }
}
