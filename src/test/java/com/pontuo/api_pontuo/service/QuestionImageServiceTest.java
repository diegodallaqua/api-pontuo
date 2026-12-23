package com.pontuo.api_pontuo.service;

import com.pontuo.api_pontuo.entity.Question;
import com.pontuo.api_pontuo.entity.QuestionImage;
import com.pontuo.api_pontuo.repository.QuestionImageRepository;
import com.pontuo.api_pontuo.repository.QuestionRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("QuestionImageService")
class QuestionImageServiceTest {

    private static final Pageable PAGINA = PageRequest.of(0, 20);

    @Mock
    private QuestionImageRepository repository;

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private ImageStorageService storage;

    @InjectMocks
    private QuestionImageService service;

    private Question questao;

    @BeforeEach
    void setUp() {
        questao = new Question("Enunciado com gráfico", null, (short) 2);
        questao.setId(10L);
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("associa a imagem à questão")
        void deveAssociarQuestao() {
            when(storage.accepts("https://cdn.pontuo.com/grafico.png")).thenReturn(true);
            when(questionRepository.findById(10L)).thenReturn(Optional.of(questao));
            when(repository.save(any(QuestionImage.class))).thenAnswer(invocation -> invocation.getArgument(0));

            QuestionImage criada = service.create(new QuestionImage("https://cdn.pontuo.com/grafico.png", null), 10L);

            assertSame(questao, criada.getQuestion());
        }

        @Test
        @DisplayName("recusa url de fora do bucket e não grava nada")
        void deveRecusarUrlDeForaDoBucket() {
            when(storage.accepts("javascript:alert(1)")).thenReturn(false);

            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.create(new QuestionImage("javascript:alert(1)", null), 10L));

            assertEquals("url deve ser a devolvida por POST /api/question-images/upload-url", ex.getMessage());
            verify(repository, never()).save(any());
        }

        @Test
        @DisplayName("falha quando a questão não existe")
        void deveFalharQuandoQuestaoNaoExiste() {
            when(storage.accepts("https://cdn.pontuo.com/grafico.png")).thenReturn(true);
            when(questionRepository.findById(99L)).thenReturn(Optional.empty());

            EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                    () -> service.create(new QuestionImage("https://cdn.pontuo.com/grafico.png", null), 99L));

            assertEquals("Question não encontrada: id=99", ex.getMessage());
            verify(repository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        private QuestionImage existente;

        @BeforeEach
        void setUpExistente() {
            existente = new QuestionImage("https://cdn.pontuo.com/antiga.png", "Legenda antiga", questao);
            existente.setId(3L);
        }

        @Test
        @DisplayName("atualiza url, legenda e questão da imagem existente")
        void deveAtualizarCampos() {
            Question outra = new Question("Outro enunciado", null, (short) 1);
            outra.setId(11L);
            when(storage.accepts("https://cdn.pontuo.com/nova.png")).thenReturn(true);
            when(repository.findById(3L)).thenReturn(Optional.of(existente));
            when(questionRepository.findById(11L)).thenReturn(Optional.of(outra));
            when(repository.save(any(QuestionImage.class))).thenAnswer(invocation -> invocation.getArgument(0));

            QuestionImage resultado = service.update(3L,
                    new QuestionImage("https://cdn.pontuo.com/nova.png", "Figura 1"), 11L);

            assertAll(
                    () -> assertEquals(3L, resultado.getId()),
                    () -> assertEquals("https://cdn.pontuo.com/nova.png", resultado.getUrl()),
                    () -> assertEquals("Figura 1", resultado.getSubtitle()),
                    () -> assertSame(outra, resultado.getQuestion()));
        }

        @Test
        @DisplayName("apaga do bucket o arquivo substituído")
        void deveApagarArquivoAnterior() {
            when(storage.accepts("https://cdn.pontuo.com/nova.png")).thenReturn(true);
            when(repository.findById(3L)).thenReturn(Optional.of(existente));
            when(questionRepository.findById(10L)).thenReturn(Optional.of(questao));
            when(repository.save(any(QuestionImage.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(repository.existsByUrl("https://cdn.pontuo.com/antiga.png")).thenReturn(false);

            service.update(3L, new QuestionImage("https://cdn.pontuo.com/nova.png", null), 10L);

            verify(storage).delete("https://cdn.pontuo.com/antiga.png");
        }

        @Test
        @DisplayName("sem mudar a url, troca a legenda de imagem antiga de fora do bucket e mantém o arquivo")
        void deveManterArquivoComMesmaUrl() {
            when(repository.findById(3L)).thenReturn(Optional.of(existente));
            when(questionRepository.findById(10L)).thenReturn(Optional.of(questao));
            when(repository.save(any(QuestionImage.class))).thenAnswer(invocation -> invocation.getArgument(0));

            QuestionImage resultado = service.update(3L,
                    new QuestionImage("https://cdn.pontuo.com/antiga.png", "Nova legenda"), 10L);

            assertEquals("Nova legenda", resultado.getSubtitle());
            verifyNoInteractions(storage);
        }

        @Test
        @DisplayName("recusa trocar a url por uma de fora do bucket e mantém a imagem como estava")
        void deveRecusarUrlDeForaDoBucket() {
            when(repository.findById(3L)).thenReturn(Optional.of(existente));
            when(storage.accepts("https://rastreador.example/pixel.gif")).thenReturn(false);

            assertThrows(IllegalArgumentException.class, () -> service.update(3L,
                    new QuestionImage("https://rastreador.example/pixel.gif", null), 10L));

            assertEquals("https://cdn.pontuo.com/antiga.png", existente.getUrl());
            verify(repository, never()).save(any());
        }

        @Test
        @DisplayName("falha quando a imagem não existe")
        void deveFalharQuandoImagemNaoExiste() {
            when(repository.findById(404L)).thenReturn(Optional.empty());

            EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                    () -> service.update(404L, new QuestionImage("https://cdn.pontuo.com/nova.png", null), 10L));

            assertEquals("QuestionImage não encontrada: id=404", ex.getMessage());
            verify(repository, never()).save(any());
        }

        @Test
        @DisplayName("falha quando a nova questão não existe")
        void deveFalharQuandoQuestaoNaoExiste() {
            when(storage.accepts("https://cdn.pontuo.com/nova.png")).thenReturn(true);
            when(repository.findById(3L)).thenReturn(Optional.of(existente));
            when(questionRepository.findById(99L)).thenReturn(Optional.empty());

            EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                    () -> service.update(3L, new QuestionImage("https://cdn.pontuo.com/nova.png", null), 99L));

            assertEquals("Question não encontrada: id=99", ex.getMessage());
            verify(repository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("delete e consultas")
    class DeleteEConsultas {

        @Test
        @DisplayName("delete remove a imagem existente e o arquivo dela")
        void deveRemoverExistente() {
            QuestionImage imagem = new QuestionImage("https://cdn.pontuo.com/grafico.png", null, questao);
            when(repository.findById(3L)).thenReturn(Optional.of(imagem));
            when(repository.existsByUrl("https://cdn.pontuo.com/grafico.png")).thenReturn(false);

            service.delete(3L);

            verify(repository).delete(imagem);
            verify(storage).delete("https://cdn.pontuo.com/grafico.png");
        }

        @Test
        @DisplayName("delete mantém o arquivo que outra imagem ainda usa")
        void deveManterArquivoCompartilhado() {
            QuestionImage imagem = new QuestionImage("https://cdn.pontuo.com/grafico.png", null, questao);
            when(repository.findById(3L)).thenReturn(Optional.of(imagem));
            when(repository.existsByUrl("https://cdn.pontuo.com/grafico.png")).thenReturn(true);

            service.delete(3L);

            verify(repository).delete(imagem);
            verifyNoInteractions(storage);
        }

        @Test
        @DisplayName("delete falha quando a imagem não existe")
        void deveFalharAoRemoverInexistente() {
            when(repository.findById(404L)).thenReturn(Optional.empty());

            EntityNotFoundException ex = assertThrows(EntityNotFoundException.class, () -> service.delete(404L));

            assertEquals("QuestionImage não encontrada: id=404", ex.getMessage());
            verify(repository, never()).delete(any());
            verifyNoInteractions(storage);
        }

        @Test
        @DisplayName("findByQuestionId falha quando a questão não existe")
        void deveFalharAoListarPorQuestaoInexistente() {
            when(questionRepository.existsById(99L)).thenReturn(false);

            EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                    () -> service.findByQuestionId(99L, null, PAGINA));

            assertEquals("Question não encontrada: id=99", ex.getMessage());
            verify(repository, never()).search(any(), any(), any());
        }
    }
}
