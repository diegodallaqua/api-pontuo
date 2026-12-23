# api-pontuo

[English](README.md) | **Português**

API REST do **Pontuo**, uma plataforma de preparação para vestibulares. Ela
mantém o catálogo de instituições, vestibulares, matérias, tópicos e questões
de múltipla escolha, e permite que estudantes montem e respondam simulados.

A API é stateless, autenticada por JWT e separa o acesso em dois perfis:
**Estudante**, que consulta o catálogo e gerencia simulados, e
**Administrador**, que também mantém o catálogo e os usuários.

## Sumário

- [Funcionalidades](#funcionalidades)
- [Tecnologias](#tecnologias)
- [Dependências](#dependências)
- [Como rodar o projeto](#como-rodar-o-projeto)
- [Banco de dados e migrations](#banco-de-dados-e-migrations)
- [Endpoints](#endpoints)
- [Autenticação e segurança](#autenticação-e-segurança)
- [Testes](#testes)
- [Integração contínua](#integração-contínua)
- [Estrutura do projeto](#estrutura-do-projeto)
- [Padrões de projeto](#padrões-de-projeto)
- [Pontos ainda abertos](#pontos-ainda-abertos)

## Funcionalidades

- **Localidades**: estados, cidades e endereços. Os 27 estados e as 5.571
  cidades do Brasil já vêm cadastrados.
- **Instituições e vestibulares**: bancas organizadoras (INEP, FUVEST, VUNESP,
  COMVEST, CEBRASPE, entre outras) e seus vestibulares por ano e etapa
  (ex.: ENEM 2025, 1º Dia e 2º Dia). Um vestibular é único pela combinação de
  instituição, ano, nome e etapa.
- **Conteúdo**: áreas do conhecimento, matérias e tópicos, organizados em
  hierarquia (ex.: Ciências da Natureza › Biologia › Genética).
- **Questões**: enunciado, explicação e dificuldade de 1 a 3, vinculadas a um
  vestibular e classificadas por tópico **ou** por matéria. Cada questão tem
  alternativas de A a E, sem letra repetida e com uma única alternativa
  correta, e pode ter imagens. A listagem é paginada e os filtros se combinam;
  `GET /api/questions/draw` sorteia questões para montar o simulado no
  servidor. O estudante só recebe o gabarito na revisão do simulado, depois
  de finalizá-lo.
- **Simulados**: o estudante cria simulados com número de questões e tempo
  máximo, inicia (um por vez), responde e finaliza. Na finalização o
  servidor corrige, calcula acertos e aproveitamento e trava o simulado. Uma
  questão não se repete no mesmo simulado, o simulado não recebe mais questões
  do que `numQuestions` e a alternativa marcada precisa pertencer à questão
  respondida. Cada estudante só enxerga os próprios simulados.
- **Desempenho**: resumo, aproveitamento por área do conhecimento, matéria,
  tópico e dificuldade, tópicos mais fracos e evolução simulado a simulado,
  calculados sobre os simulados finalizados.
- **Usuários e acesso**: cadastro público (sempre como Estudante), login por
  username ou email, logout que invalida o token e gestão de usuários e
  perfis pelo administrador.

## Tecnologias

| Tecnologia | Versão | Uso |
|---|---|---|
| Java | 17 | Linguagem |
| Spring Boot | 4.1.1 | Base da aplicação |
| Spring Web MVC | 7.0 | API REST |
| Spring Data JPA / Hibernate | 7.4 | Persistência |
| Spring Security + OAuth2 Resource Server | 7.1 | Autenticação JWT (HS256) e autorização por perfil |
| Jakarta Bean Validation (Hibernate Validator) | 9.1 | Validação das requisições |
| MariaDB | 12.3 (versão usada no desenvolvimento) | Banco de dados |
| Flyway | 12.4 | Migrations do banco |
| JUnit, Mockito, AssertJ, MockMvc | JUnit 6 / Mockito 5 | Testes automatizados |
| Maven (via Maven Wrapper) | incluso no projeto | Build e dependências |
| GitHub Actions | — | Integração contínua |

## Dependências

Declaradas no [`pom.xml`](pom.xml). As versões são gerenciadas pelo
`spring-boot-starter-parent` 4.1.1, exceto o spring-dotenv, gerenciado pelo
seu próprio BOM (5.1.0).

| Dependência | Para que serve |
|---|---|
| `spring-boot-starter-webmvc` | Controllers REST, conversão JSON e servidor embutido |
| `spring-boot-starter-data-jpa` | Repositórios e mapeamento das entidades com Hibernate |
| `spring-boot-starter-security` | Filtros de segurança, regras de acesso e BCrypt |
| `spring-boot-starter-oauth2-resource-server` | Emissão e validação dos tokens JWT |
| `spring-boot-starter-validation` | Anotações de validação nos DTOs (`@NotBlank`, `@Size`...) |
| `spring-boot-starter-flyway` + `flyway-mysql` | Execução das migrations no MariaDB |
| `mariadb-java-client` | Driver JDBC do MariaDB |
| `springboot4-dotenv` | Carrega as variáveis do arquivo `.env` |
| `spring-boot-starter-webmvc-test` | JUnit, Mockito, AssertJ e MockMvc |
| `spring-boot-starter-security-test` | Simulação de usuários e tokens nos testes |
| `spring-boot-starter-data-jpa-test` | Testes de repositório com `@DataJpaTest` |

Não é preciso instalar nada disso manualmente: o Maven baixa as dependências
no primeiro build.

## Como rodar o projeto

### 1. Pré-requisitos

- [Git](https://git-scm.com/)
- [JDK 17](https://adoptium.net/) ou superior
- [MariaDB](https://mariadb.org/download/) rodando em `localhost:3306`

O Maven não precisa estar instalado: o projeto inclui o Maven Wrapper
(`mvnw` e `mvnw.cmd`).

### 2. Clonar o repositório

```bash
git clone https://github.com/diegodallaqua/api-pontuo.git
cd api-pontuo
```

### 3. Criar o banco e o usuário

Conecte-se ao MariaDB como root (`mariadb -u root -p`) e execute:

```sql
CREATE DATABASE db_pontuo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'db_pontuo'@'localhost' IDENTIFIED BY 'troque_esta_senha';
GRANT ALL PRIVILEGES ON db_pontuo.* TO 'db_pontuo'@'localhost';
```

Crie apenas o banco vazio: as tabelas e os dados de referência são criados
pelas migrations na primeira execução. Se o MariaDB estiver em outro host ou
porta, ajuste `spring.datasource.url` em
[`application.properties`](src/main/resources/application.properties).

### 4. Configurar as variáveis de ambiente

Copie o modelo para `.env` na raiz do projeto:

```bash
cp .env.example .env
```

No PowerShell: `Copy-Item .env.example .env`.

Preencha o `.env`:

| Variável | Descrição |
|---|---|
| `DB_USERNAME` | Usuário criado no passo 3 |
| `DB_PASSWORD` | Senha desse usuário |
| `JWT_SECRET` | Segredo de assinatura dos tokens, com no mínimo 32 caracteres. Com o perfil `prod`, precisa ser Base64 de pelo menos 32 bytes, como o gerado abaixo |
| `CORS_ALLOWED_ORIGINS` | Opcional. Origens liberadas para chamar a API pelo navegador, separadas por vírgula. Padrão: `http://localhost:*,http://127.0.0.1:*` |
| `R2_ACCOUNT_ID`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET`, `R2_PUBLIC_URL` | Opcionais. Bucket do Cloudflare R2 das imagens das questões (veja [Upload de imagens](#upload-de-imagens)). Sem elas o upload de imagens responde 503 |

Para gerar um `JWT_SECRET` aleatório:

```bash
openssl rand -base64 48
```

No PowerShell:

```powershell
$bytes = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)
```

O `.env` não é versionado. Sem `JWT_SECRET` a aplicação não sobe, para evitar
que rode com uma chave conhecida. Pelo mesmo motivo, com o perfil `prod` ela
recusa os segredos de exemplo da CI e dos testes.

### 5. Iniciar a aplicação

```bash
./mvnw spring-boot:run
```

No Windows: `.\mvnw.cmd spring-boot:run`.

Na primeira execução o Maven baixa as dependências e o Flyway cria a estrutura
do banco. O log deve mostrar
`Successfully applied 9 migrations to schema db_pontuo`. A API fica
disponível em `http://localhost:8080`.

Para gerar e executar o jar:

```bash
./mvnw clean package
java -jar target/api-pontuo-0.0.1-SNAPSHOT.jar
```

Execute o jar a partir da raiz do projeto, onde está o `.env`.

### 6. Criar a primeira conta e fazer login

Troque `<senha>` por uma senha sua, de 8 a 72 caracteres.

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"maria","email":"maria@email.com","birthDate":"2001-03-09","password":"<senha>"}'
```

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"maria","password":"<senha>"}'
```

Use o `accessToken` da resposta nas demais requisições:

```bash
curl http://localhost:8080/api/auth/me -H "Authorization: Bearer SEU_TOKEN"
```

No PowerShell, chame `curl.exe` em vez de `curl`, ou use um cliente como
Postman ou Insomnia.

### 7. Criar o primeiro administrador

O cadastro público só cria estudantes, e a gestão de usuários exige perfil de
administrador. Promova a primeira conta direto no banco:

```sql
UPDATE users SET user_role_id = 1, token_version = token_version + 1 WHERE username = '<seu-username>';
```

Faça login de novo para receber um token com o perfil atualizado. Somar 1 em
`token_version` invalida os tokens já emitidos; faça o mesmo sempre que mudar
perfil ou senha direto no banco.

## Banco de dados e migrations

A estrutura do banco é versionada com Flyway, em
[`src/main/resources/db/migration`](src/main/resources/db/migration). As
migrations rodam automaticamente sempre que a aplicação sobe, antes do
Hibernate validar as entidades (`ddl-auto=validate`).

| Migration | O que faz |
|---|---|
| `V1__criar_tabelas.sql` | Cria as 15 tabelas, índices e chaves estrangeiras |
| `V2__inserir_dados_de_referencia.sql` | Áreas, matérias, tópicos, estados, cidades, endereços, instituições, vestibulares e perfis |
| `V3__corrigir_numero_do_endereco_da_coperve.sql` | Corrige o número de um endereço cadastrado como 0 |
| `V4__incluir_etapa_na_chave_unica_de_vestibular.sql` | Inclui a etapa na chave única de `entrance_exam` |
| `V5__inserir_etapas_de_vestibular.sql` | Cadastra as etapas que faltavam (ENEM 2º Dia, 2ª fases e etapas do PAS) |
| `V6__tornar_etapa_de_vestibular_obrigatoria.sql` | Torna `entrance_exam.stage` obrigatória |
| `V7__adicionar_estrutura_de_desempenho.sql` | Adiciona `mock_exam_has_question.is_correct`, `mock_exam.answered_count` e a tabela `mock_exam_subject_result` |
| `V8__calcular_desempenho_dos_simulados_existentes.sql` | Congela a correção das respostas já dadas e recalcula no servidor os resultados dos simulados já finalizados |
| `V9__remover_redundancias_e_reforcar_integridade.sql` | Remove dois índices redundantes e a tabela `mock_exam_subject_result` (o boletim passa a ser calculado); adiciona o `CHECK` de tópico OU matéria em `question` e a chave estrangeira composta que garante que a alternativa marcada é da questão do vínculo |

Regras para alterar o banco:

- **Nunca edite uma migration já aplicada.** O Flyway guarda um checksum de
  cada arquivo e recusa iniciar a aplicação se um deles mudar.
- Toda mudança vira um arquivo novo, com a próxima versão
  (ex.: `V7__adicionar_coluna_x.sql`).
- Se uma migration falhar, a aplicação não sobe e o log mostra o erro do banco
  e a linha do SQL.

Para ver em que versão o banco está:

```sql
SELECT version, description, installed_on, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

Bancos criados antes da adoção do Flyway já tinham o equivalente à V1 e à V2.
Por isso o projeto usa `spring.flyway.baseline-on-migrate=true` com
`baseline-version=2`: nesses bancos o Flyway registra a versão 2 como ponto de
partida e aplica só as migrations seguintes. Um banco vazio não é afetado e
recebe todas desde a V1.

## Endpoints

A documentação completa de cada endpoint — corpo da requisição, respostas,
status codes e exemplo cURL — está no Swagger UI, em
`http://localhost:8080/swagger-ui.html` com a aplicação rodando, e em produção
em `https://api-pontuo.onrender.com/swagger-ui.html`. Para chamar as
rotas protegidas por ele, faça login, clique em **Authorize** e cole o
`accessToken`. A especificação fica em
[`src/main/resources/static/openapi.yaml`](src/main/resources/static/openapi.yaml)
e também é servida em `/openapi.yaml`; ao criar ou alterar um endpoint,
atualize esse arquivo (o `OpenApiSpecTest` falha se uma rota ficar de fora).

Todos os recursos seguem o mesmo padrão CRUD:

| Método | Rota | Resposta |
|---|---|---|
| `GET` | `/api/<recurso>` | Lista paginada, com filtros opcionais |
| `GET` | `/api/<recurso>/{id}` | Um registro, ou `404` |
| `POST` | `/api/<recurso>` | `201` com o registro criado |
| `PUT` | `/api/<recurso>/{id}` | Registro atualizado |
| `DELETE` | `/api/<recurso>/{id}` | `204` |

| Recurso | Rota | Filtros da listagem | `search` procura em |
|---|---|---|---|
| Estados | `/api/states` | — | `name` |
| Cidades | `/api/cities` | `stateId` | `name` |
| Endereços | `/api/addresses` | `cityId` | `street`, `neighborhood`, `complement` |
| Instituições | `/api/institutions` | `acronym` | `name`, `acronym` |
| Vestibulares | `/api/entrance-exams` | `institutionId`, `year` | `name`, `stage` |
| Áreas do conhecimento | `/api/knowledge-areas` | — | `description` |
| Matérias | `/api/subjects` | `knowledgeAreaId` | `description` |
| Tópicos | `/api/topics` | `subjectId` | `description` |
| Questões | `/api/questions` | `entranceExamId`, `knowledgeAreaId`, `subjectId`, `topicId`, `difficulty` | `statement` |
| Alternativas | `/api/answer-options` | `questionId` | `text` |
| Imagens de questões | `/api/question-images` | `questionId` | `subtitle` |
| Simulados | `/api/mock-exams` | `userId` (o estudante só lista os próprios) | `name` |
| Questões do simulado | `/api/mock-exam-questions` | `mockExamId`, `questionId` | `statement` da questão |
| Usuários | `/api/users` | `userRoleId` | `username`, `email` |
| Perfis | `/api/user-roles` | — | `description` |

Quando mais de um filtro é enviado, vale apenas o primeiro na ordem da tabela
— exceto em `/api/questions`, onde todos os filtros valem juntos. O `search`
fica fora dessa ordem: ele sempre se soma ao filtro que estiver valendo.

### Paginação

Toda listagem (`GET /api/<recurso>`) é paginada, além dos filtros:

| Parâmetro | Padrão | Observações |
|---|---|---|
| `page` | `1` | Número da página, a partir de 1; zero ou negativo responde `400` |
| `limit` | `20` | Tamanho da página, de 1 a 100; fora disso responde `400` |

O resultado sai ordenado por `id`, então nenhum registro aparece em duas
páginas. A resposta é um envelope, e não uma lista solta:

```json
{
  "content": [ { "id": 1, "name": "..." } ],
  "page": 1,
  "limit": 20,
  "totalElements": 137,
  "totalPages": 7,
  "last": false
}
```

As rotas de desempenho e `GET /api/questions/draw` não são paginadas.

### Busca

Toda listagem, e também `GET /api/questions/draw`, aceita `search`: um trecho
de texto, de até 100 caracteres, procurado sem diferenciar maiúsculas nos
campos da última coluna da tabela acima. `?search=rio` em `/api/cities` devolve
"Rio de Janeiro" e "Rio Branco". Valor vazio é ignorado, e `%` e `_` valem como
texto, não como curinga. Nas questões a busca nunca olha a `explanation`, o que
deixaria o estudante sondar o gabarito.

### Questões: filtros e sorteio

Em `GET /api/questions` cada filtro se soma aos outros, então
`?entranceExamId=1&knowledgeAreaId=2` devolve as questões daquele vestibular
naquela área. Como a questão é classificada por tópico **ou** por matéria,
`subjectId` e `knowledgeAreaId` valem pelos dois caminhos: a matéria (ou área)
da própria questão e a do tópico dela.

`GET /api/questions/draw` aceita os mesmos filtros mais `size` (padrão 10, até
100) e devolve as questões já embaralhadas — o simulado é montado no servidor,
sem o cliente baixar o catálogo para escolher. Quando há menos questões que o
pedido, devolve as que existem.

### O gabarito só chega ao estudante na revisão

O gabarito e a explicação são entregues ao estudante depois da finalização, em
`GET /api/mock-exams/{id}/review`. No catálogo, `rightAnswer` só é preenchido
para o administrador, que precisa dele para revisar o cadastro; para o
estudante o campo nem aparece no JSON. A explicação também fica nula nas
consultas de catálogo, alternativas e imagens. Em `/api/mock-exam-questions`, `correct`
e a explicação só têm valor para o estudante depois da finalização; o
administrador pode revisar esses dados antes. A correção é congelada no momento da resposta
(`is_correct`): se o administrador corrigir o gabarito depois, o histórico do
estudante não muda.

### Simulados: ciclo de vida

| Etapa | Rota | O que acontece |
|---|---|---|
| Criar | `POST /api/mock-exams` | Corpo: `name`, `numQuestions`, `maxTime` e `userId` opcional. Sem `userId`, o dono é o usuário do token; só o administrador cria para outra pessoa. |
| Montar | `POST /api/mock-exam-questions` | Vincula questões, no máximo `numQuestions`. Pode ser feito antes do início. |
| Iniciar | `POST /api/mock-exams/{id}/start` | Grava `startedAt`. Só a partir daqui as questões podem ser respondidas. `409` se o dono tiver outro simulado em andamento. |
| Responder | `POST` ou `PUT /api/mock-exam-questions` | Corpo: `mockExamId`, `questionId`, `answerOptionId`. O servidor registra `answeredAt` e a correção; `answerOptionId` nulo limpa a resposta. |
| Finalizar | `POST /api/mock-exams/{id}/finish` | Calcula e grava `answeredCount`, `correctCount` e `accuracy`, trava o simulado e devolve o boletim. |
| Consultar o boletim | `GET /api/mock-exams/{id}/result` | Simulado e aproveitamento por matéria, calculado das respostas (lista vazia antes da finalização). Cada matéria vem no mesmo formato de `/api/performance/me/subjects`. |
| Revisar | `GET /api/mock-exams/{id}/review` | Questões na ordem da prova, cada uma com a alternativa marcada, a correção, a `explanation`, as imagens e todas as alternativas com `rightAnswer`. `409` antes da finalização. |

Regras:

- `accuracy` é `correctCount / numQuestions`, em porcentagem com duas casas:
  questão em branco, ou que nem chegou a ser vinculada, conta como erro. No
  boletim por matéria o total é o de questões vinculadas daquela matéria.
- A matéria de uma questão é a do tópico dela ou, sem tópico, a da própria
  questão. É uma regra única, calculada na hora sobre a classificação atual:
  se o administrador reclassificar uma questão, o boletim, a análise por
  matéria e a evolução mudam juntos. O banco garante que a questão tem tópico
  OU matéria (`CHECK`).
- Cada estudante tem um simulado em andamento por vez, para não abrir outro
  com as mesmas questões e ver o gabarito durante a prova. Finalizar o
  primeiro, ou o prazo dele vencer, libera o próximo.
- Depois de finalizado, o simulado e as respostas não mudam: `PUT` e `DELETE`
  nas questões e `PUT` no simulado respondem `409`. Excluir o simulado
  continua permitido e leva as respostas junto.
- O prazo é `startedAt + maxTime`. Depois do início, `maxTime` não pode mudar.
  Após o prazo, criar, alterar ou apagar vínculos e editar o simulado retorna
  `409`. `finish` continua permitido e registra `finishedAt` no prazo, mesmo
  se a chamada chegar mais tarde. A API não finaliza simulados em segundo plano.
- O banco garante que a alternativa marcada é da questão respondida. Pelo
  mesmo motivo, uma alternativa já marcada em algum simulado não pode ser
  movida para outra questão (`409`).
- `startedAt`, `finishedAt`, `correctCount` e `accuracy` não são mais aceitos
  no corpo; se enviados, são ignorados.
- O estudante só lê e altera os próprios simulados e respostas (`403` para os
  de outra pessoa). O administrador acessa todos.

### Desempenho do estudante

Calculado só sobre simulados finalizados. Cada rota existe em
`/api/performance/me/...` (o dono do token) e em
`/api/performance/users/{userId}/...` (exclusiva do administrador).

| Rota | Retorno | Filtros além de `from` e `to` |
|---|---|---|
| `/overview` | Simulados finalizados, questões, respondidas, acertos, aproveitamento e duração média em minutos | — |
| `/knowledge-areas` | Aproveitamento por área do conhecimento | `entranceExamId` |
| `/subjects` | Aproveitamento por matéria | `entranceExamId`, `knowledgeAreaId` |
| `/topics` | Aproveitamento por tópico (só questões classificadas por tópico) | `entranceExamId`, `subjectId` |
| `/difficulty` | Aproveitamento por dificuldade (`id` é o nível, de 1 a 3) | `entranceExamId` |
| `/weak-topics` | Tópicos com menor aproveitamento | `entranceExamId`, `minQuestions` (padrão 5), `limit` (padrão 5, até 50) |
| `/evolution` | Resultado de cada simulado em ordem cronológica; com `subjectId`, o resultado naquela matéria | `subjectId` |

`from` e `to` são datas ISO (`2026-09-01`), inclusivas, aplicadas sobre a data
de finalização. No resumo e na evolução geral o aproveitamento é
`acertos / numQuestions`; nos detalhamentos é `acertos / questões vinculadas`
do grupo, já que `numQuestions` não se divide por matéria.

Exemplo de `GET /api/performance/me/subjects`:

```json
[
  { "id": 5, "description": "Biologia", "questions": 12, "answered": 11, "correct": 8, "accuracy": 66.67 },
  { "id": 7, "description": "Química", "questions": 8, "answered": 8, "correct": 3, "accuracy": 37.50 }
]
```

Respostas de erro:

| Status | Quando | Corpo |
|---|---|---|
| `400` | Corpo da requisição, parâmetro de query ou id do path inválido (zero, negativo ou não numérico) | Mensagem por campo ou parâmetro: `{"stage": "stage é obrigatório"}`, `{"id": "id deve ser maior que zero"}` |
| `400` | JSON malformado ou com campo no tipo errado | `{"message": "..."}` |
| `401` | Sem token, token inválido, expirado, revogado ou anterior a uma mudança na conta; ou login incorreto | `{"message": "..."}` |
| `403` | Perfil sem permissão para o recurso, ou registro de outro usuário | `{"message": "..."}` |
| `404` | Registro ou registro relacionado não encontrado, ou rota inexistente | `{"message": "Address não encontrado: id=99"}` |
| `405` | Método HTTP não aceito pela rota | `{"message": "..."}` com os métodos aceitos, mais o header `Allow` |
| `409` | Regra de negócio violada (ex.: username já cadastrado, simulado já finalizado) ou registro ainda em uso (ex.: apagar questão que está em algum simulado) | `{"message": "..."}` |
| `415` | `Content-Type` diferente de `application/json` | `{"message": "..."}` |
| `500` | Erro inesperado no servidor (o detalhe vai para o log, não para a resposta) | `{"message": "Erro interno inesperado. Tente novamente mais tarde."}` |

## Autenticação e segurança

A API não usa sessão nem cookie: a identidade de cada requisição vem do header
`Authorization: Bearer <token>`. Os tokens são assinados em HS256 e as senhas
são gravadas com BCrypt.

### Endpoints de autenticação

| Método | Rota | Acesso | Descrição |
|---|---|---|---|
| `POST` | `/api/auth/register` | público | Cria conta. O perfil é sempre `Estudante`, definido pelo servidor. O `username` aceita letras sem acento, números, ponto, hífen e sublinhado. |
| `POST` | `/api/auth/login` | público | Recebe `username` (aceita username ou email) e `password`; devolve o token. |
| `POST` | `/api/auth/logout` | autenticado | Invalida o token usado na requisição. |
| `GET` | `/api/auth/me` | autenticado | Dados do usuário dono do token. |

Resposta do login:

```json
{
  "tokenType": "Bearer",
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "expiresIn": 7200,
  "user": { "id": 1, "username": "maria", "userRole": { "id": 2, "description": "Estudante" } }
}
```

### Proteção das rotas

Nenhuma rota `/api/**` responde sem token, exceto `login` e `register`.

| Rota | Estudante | Administrador |
|---|---|---|
| `GET` no catálogo (estados, cidades, endereços, instituições, vestibulares, áreas, matérias, tópicos, questões, alternativas, imagens) | leitura | leitura |
| `POST`/`PUT`/`PATCH`/`DELETE` no catálogo | negado (403) | permitido |
| `/api/mock-exams/**`, `/api/mock-exam-questions/**` | CRUD dos próprios simulados (403 nos de outro) | CRUD de todos |
| `/api/performance/me/**` | próprio desempenho | próprio desempenho |
| `/api/performance/users/**` | negado (403) | desempenho de qualquer usuário |
| `/api/users/**`, `/api/user-roles/**` | negado (403) | permitido |

As permissões vêm do perfil (`user_role`) do usuário. A descrição é
normalizada em authority (`Administrador` vira `ROLE_ADMINISTRADOR`) e gravada
no claim `roles` do token.

### Configuração

| Propriedade | Descrição |
|---|---|
| `security.jwt.secret` | Chave HS256, vinda de `JWT_SECRET` |
| `security.jwt.issuer` | Emissor gravado e validado no token (`api-pontuo`) |
| `security.jwt.expiration-minutes` | Validade do token, em minutos (padrão: 120) |
| `security.cors.allowed-origins` | Origens liberadas no CORS, vindas de `CORS_ALLOWED_ORIGINS` |
| `storage.r2.*` | Bucket do Cloudflare R2 das imagens das questões, vindo das variáveis `R2_*` |

### CORS

O navegador bloqueia as chamadas de um frontend em outra origem enquanto a API
não as libera, então as origens permitidas ficam em
`security.cors.allowed-origins`. O padrão (`http://localhost:*,http://127.0.0.1:*`)
cobre o servidor de desenvolvimento do React em qualquer porta (o Vite usa a
5173 e o Create React App, a 3000, e ambos trocam de porta quando ela está
ocupada); em produção aponte `CORS_ALLOWED_ORIGINS` para o domínio do app.

Os métodos liberados são `GET`, `POST`, `PUT`, `PATCH`, `DELETE` e `OPTIONS`, e
os headers, `Authorization`, `Content-Type` e `Accept`. O preflight (`OPTIONS`)
é respondido antes das regras de autorização, então não exige token. Não há
envio de credenciais: a identidade vem do header `Authorization`, não de
cookie.

### Upload de imagens

Os arquivos das imagens das questões ficam num bucket do Cloudflare R2 e não
passam pela API. O frontend:

1. Chama `POST /api/question-images/upload-url` com o `contentType` e o `size`
   do arquivo e recebe uma `uploadUrl` assinada, válida por 10 minutos.
2. Envia o arquivo com `PUT` para a `uploadUrl`, com os `headers` devolvidos.
3. Cadastra a imagem em `POST /api/question-images` com a `url` devolvida.

A assinatura cobre o tipo e o tamanho do arquivo, então o R2 recusa um arquivo
diferente. São aceitos PNG, JPEG, WebP e GIF, até 5 MB. Excluir uma imagem, ou
trocar a `url` dela, apaga também o arquivo anterior do bucket; excluir uma
questão faz o mesmo com as imagens dela.

A API só cadastra a `url` de um arquivo do próprio bucket, e outro endereço
responde `409`. Sem as variáveis `R2_*`, basta que a `url` seja `https`.

O navegador envia o `PUT` direto ao R2, então o bucket precisa da própria
política de CORS (R2 > bucket > Settings > CORS Policy):

```json
[
  {
    "AllowedOrigins": ["http://localhost:5173", "https://pontuo.vercel.app"],
    "AllowedMethods": ["PUT"],
    "AllowedHeaders": ["Content-Type"],
    "MaxAgeSeconds": 3600
  }
]
```

Ajuste `http://localhost:5173` para a porta em que o React roda localmente.

### Como funciona o logout

O JWT é autocontido, então descartá-lo no cliente não o invalidaria no
servidor. O logout registra o `jti` do token numa lista de revogados,
consultada em toda requisição até o token expirar.

Essa lista fica em memória: é perdida quando a aplicação reinicia e não é
compartilhada entre instâncias. Para rodar em mais de um servidor, troque o
`TokenRevocationService` por um armazenamento compartilhado, como Redis ou uma
tabela no banco.

### Mudança na conta

O token guarda o id do usuário e a versão da conta (`users.token_version`),
conferidos no banco em toda requisição. Alterar o usuário em
`PUT /api/users/{id}` soma 1 nessa versão, então os tokens que ele já tinha
passam a receber `401`, assim como os de uma conta excluída.

## Testes

Os testes são automatizados com JUnit, Mockito e MockMvc. Para rodar a suíte:

```bash
./mvnw test
```

| Tipo | O que cobre | Precisa de banco? |
|---|---|---|
| Unitários | Services, segurança (JWT, revogação), tratamento de erros e validação dos DTOs | Não |
| Web (`@WebMvcTest`) | Permissões por perfil, fluxo de cadastro/login/logout e respostas dos controllers | Não |
| Repositório (`@DataJpaTest`) | Consultas e restrições do banco | Sim |
| Integração (`@SpringBootTest`) | Contexto completo da aplicação e regras de simulado | Sim |

Os testes com banco usam o MariaDB configurado no `application.properties` e
desfazem tudo o que gravam ao final de cada teste. Quando não há MariaDB em
`localhost:3306`, eles são pulados em vez de falhar.

## Integração contínua

O workflow [`.github/workflows/ci.yml`](.github/workflows/ci.yml) roda a cada
push na `main` e em pull requests. Ele sobe um MariaDB vazio, aplica as
migrations e executa `./mvnw -B verify`, incluindo os testes com banco.

## Estrutura do projeto

```
src/main/java/com/pontuo/api_pontuo
├── config        # SecurityConfig: regras de acesso, CORS, JWT e BCrypt
├── controller    # Endpoints REST
├── dto           # Records de requisição e resposta, com validação
├── entity        # Entidades JPA
├── exception     # Tratamento global de erros
├── repository    # Repositórios Spring Data
├── security      # Emissão, validação e revogação de tokens
└── service       # Regras de negócio
src/main/resources
├── application.properties
└── db/migration  # Migrations do Flyway
src/test/java/com/pontuo/api_pontuo
└── ...           # Testes, espelhando os pacotes acima, e utilitários em support/
```

## Padrões de projeto

O projeto usa os mesmos padrões explorados no lab
[Explorando Padrões de Projetos na Prática com Java](https://github.com/digitalinnovationone/lab-padroes-projeto-spring),
da DIO. Cada pacote tem um `package-info.java` explicando o padrão que o
sustenta, visível também no Javadoc gerado.

| Padrão | Onde está | Como aparece |
|---|---|---|
| **Singleton** | `service`, `controller`, `security`, `config` | Todo componente (`@Service`, `@RestController`, `@Component`, `@Bean`) é um bean de escopo singleton: o contêiner cria uma instância e a injeta por construtor. Sem campo estático nem `getInstance()`, o que mantém as classes testáveis com mocks. |
| **Repository** | [`repository`](src/main/java/com/pontuo/api_pontuo/repository) | Cada interface estende `JpaRepository` e expõe consultas em termos de domínio (`findByUsername`, `existsByEmail`). O Spring Data gera a implementação em tempo de execução. |
| **Facade** | [`controller`](src/main/java/com/pontuo/api_pontuo/controller) | Cada controller expõe uma rota simples e esconde do cliente o service, os repositórios, a validação e a conversão DTO ↔ entidade. Exemplo comentado: [`AddressController`](src/main/java/com/pontuo/api_pontuo/controller/AddressController.java). |
| **Strategy** | [`security`](src/main/java/com/pontuo/api_pontuo/security) | Pontos de extensão do Spring Security definidos como interface: `AppUserDetailsService` (`UserDetailsService`), `RevokedTokenValidator` e `TokenVersionValidator` (`OAuth2TokenValidator<Jwt>`) e o `PasswordEncoder` escolhido em um único `@Bean`. Quem chama depende da interface, não da implementação. |

Diferença em relação ao lab: lá o Strategy é aplicado também na camada de
negócio (`ClienteService` + `ClienteServiceImpl`). Aqui cada domínio tem uma
implementação só, e os controllers injetam a classe concreta do service. Se
algum domínio passar a ter mais de uma variação de regra, o caminho é extrair a
interface e mover a implementação atual para `service/impl`, sem mudar os
controllers além do tipo injetado.

O lab também usa uma Facade de integração externa (ViaCEP, via OpenFeign) para
completar endereços pelo CEP. Esta API não consome serviços externos: os
endereços já vêm cadastrados pelas migrations.

## Pontos ainda abertos

- A API aplica o prazo nas alterações, mas a finalização ainda depende de uma
  chamada a `finish`; não há tarefa em segundo plano.
- O tempo gasto em cada questão ainda não é registrado; a duração só existe
  para o simulado inteiro.
- Não há rate limiting nem bloqueio temporário após tentativas de login
  falhas.
- Não há refresh token: quando o token expira, é preciso fazer login de novo.
