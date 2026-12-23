# api-pontuo

**English** | [Português](README.pt-BR.md)

REST API for **Pontuo**, a platform for preparing for Brazilian university
entrance exams (*vestibulares*). It manages a catalog of institutions,
entrance exams, subjects, topics and multiple-choice questions, and lets
students build and answer mock exams.

The API is stateless, authenticated with JWT, and splits access into two
roles: **Estudante** (student), who reads the catalog and manages mock exams,
and **Administrador** (administrator), who also maintains the catalog and the
users.

## Table of contents

- [Features](#features)
- [Technologies](#technologies)
- [Dependencies](#dependencies)
- [Running the project](#running-the-project)
- [Database and migrations](#database-and-migrations)
- [Endpoints](#endpoints)
- [Authentication and security](#authentication-and-security)
- [Tests](#tests)
- [Continuous integration](#continuous-integration)
- [Project structure](#project-structure)
- [Design patterns](#design-patterns)
- [Known limitations](#known-limitations)

## Features
 
- **Locations**: states, cities and addresses. All 27 Brazilian states and
  5,571 cities come preloaded.
- **Institutions and entrance exams**: exam boards (INEP, FUVEST, VUNESP,
  COMVEST, CEBRASPE and others) and their entrance exams by year and stage
  (e.g. ENEM 2025, "1º Dia" and "2º Dia"). An entrance exam is unique by
  institution, year, name and stage.
- **Content**: knowledge areas, subjects and topics, organized as a hierarchy
  (e.g. Natural Sciences › Biology › Genetics).
- **Questions**: statement, explanation and difficulty from 1 to 3, linked to
  an entrance exam and classified by topic **or** by subject. Each question
  has answer options A to E, with no repeated letter and a single correct
  option, and may have images. The listing is paginated and its filters
  combine; `GET /api/questions/draw` draws questions to assemble a mock exam
  on the server. Students only get the answer key in the mock exam review,
  after finishing it.
- **Mock exams**: students create mock exams with a number of questions and a
  time limit, then start (one at a time), answer and finish them. On finish
  the server grades the exam, computes correct answers and accuracy, and locks
  it. A question cannot appear twice in the same mock exam, a mock exam cannot
  hold more questions than `numQuestions`, and the selected option must belong
  to the answered question. Each student only sees their own mock exams.
- **Performance**: overview, accuracy by knowledge area, subject, topic and
  difficulty, weakest topics and progress over time, computed from finished
  mock exams.
- **Users and access**: public sign-up (always as a student), login with
  username or email, logout that invalidates the token, and user and role
  management by administrators.

## Technologies

| Technology | Version | Purpose |
|---|---|---|
| Java | 17 | Language |
| Spring Boot | 4.1.1 | Application framework |
| Spring Web MVC | 7.0 | REST API |
| Spring Data JPA / Hibernate | 7.4 | Persistence |
| Spring Security + OAuth2 Resource Server | 7.1 | JWT authentication (HS256) and role-based authorization |
| Jakarta Bean Validation (Hibernate Validator) | 9.1 | Request validation |
| MariaDB | 12.3 (version used in development) | Database |
| Flyway | 12.4 | Database migrations |
| JUnit, Mockito, AssertJ, MockMvc | JUnit 6 / Mockito 5 | Automated tests |
| Maven (via Maven Wrapper) | bundled with the project | Build and dependencies |
| GitHub Actions | — | Continuous integration |

## Dependencies

Declared in [`pom.xml`](pom.xml). Versions are managed by
`spring-boot-starter-parent` 4.1.1, except spring-dotenv, which is managed by
its own BOM (5.1.0).

| Dependency | Purpose |
|---|---|
| `spring-boot-starter-webmvc` | REST controllers, JSON conversion and embedded server |
| `spring-boot-starter-data-jpa` | Repositories and entity mapping with Hibernate |
| `spring-boot-starter-security` | Security filters, access rules and BCrypt |
| `spring-boot-starter-oauth2-resource-server` | Issuing and validating JWT tokens |
| `spring-boot-starter-validation` | Validation annotations on DTOs (`@NotBlank`, `@Size`...) |
| `spring-boot-starter-flyway` + `flyway-mysql` | Running migrations on MariaDB |
| `mariadb-java-client` | MariaDB JDBC driver |
| `springboot4-dotenv` | Loads variables from the `.env` file |
| `spring-boot-starter-webmvc-test` | JUnit, Mockito, AssertJ and MockMvc |
| `spring-boot-starter-security-test` | Mock users and tokens in tests |
| `spring-boot-starter-data-jpa-test` | Repository tests with `@DataJpaTest` |

You don't need to install any of these manually: Maven downloads them on the
first build.

## Running the project

### 1. Prerequisites

- [Git](https://git-scm.com/)
- [JDK 17](https://adoptium.net/) or later
- [MariaDB](https://mariadb.org/download/) running on `localhost:3306`

Maven does not need to be installed: the project includes the Maven Wrapper
(`mvnw` and `mvnw.cmd`).

### 2. Clone the repository

```bash
git clone https://github.com/diegodallaqua/api-pontuo.git
cd api-pontuo
```

### 3. Create the database and user

Connect to MariaDB as root (`mariadb -u root -p`) and run:

```sql
CREATE DATABASE db_pontuo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'db_pontuo'@'localhost' IDENTIFIED BY 'change_this_password';
GRANT ALL PRIVILEGES ON db_pontuo.* TO 'db_pontuo'@'localhost';
```

Create only the empty database: tables and reference data are created by the
migrations on the first run. If MariaDB runs on another host or port, change
`spring.datasource.url` in
[`application.properties`](src/main/resources/application.properties).

### 4. Configure the environment variables

Copy the template to `.env` in the project root:

```bash
cp .env.example .env
```

In PowerShell: `Copy-Item .env.example .env`.

Fill in `.env`:

| Variable | Description |
|---|---|
| `DB_USERNAME` | User created in step 3 |
| `DB_PASSWORD` | That user's password |
| `JWT_SECRET` | Token signing secret, at least 32 characters. With the `prod` profile it must be Base64 of at least 32 bytes, like the one generated below |
| `CORS_ALLOWED_ORIGINS` | Optional. Origins allowed to call the API from a browser, comma separated. Default: `http://localhost:*,http://127.0.0.1:*` |
| `R2_ACCOUNT_ID`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_BUCKET`, `R2_PUBLIC_URL` | Optional. Cloudflare R2 bucket for question images (see [Image upload](#image-upload)). Without them image upload answers 503 |

To generate a random `JWT_SECRET`:

```bash
openssl rand -base64 48
```

In PowerShell:

```powershell
$bytes = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Convert]::ToBase64String($bytes)
```

`.env` is not committed. Without `JWT_SECRET` the application refuses to
start, so it never runs with a known key. For the same reason, with the `prod`
profile it rejects the sample secrets used by CI and the tests.

### 5. Start the application

```bash
./mvnw spring-boot:run
```

On Windows: `.\mvnw.cmd spring-boot:run`.

On the first run Maven downloads the dependencies and Flyway creates the
database structure. The log should show
`Successfully applied 9 migrations to schema db_pontuo`. The API is available
at `http://localhost:8080`.

To build and run the jar:

```bash
./mvnw clean package
java -jar target/api-pontuo-0.0.1-SNAPSHOT.jar
```

Run the jar from the project root, where `.env` lives.

### 6. Create the first account and log in

Replace `<pass>` with a password of your own, from 8 to 72 characters.

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"maria","email":"maria@email.com","birthDate":"2001-03-09","password":"<pass>"}'
```

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"maria","password":"<pass>"}'
```

Use the `accessToken` from the response in the other requests:

```bash
curl http://localhost:8080/api/auth/me -H "Authorization: Bearer YOUR_TOKEN"
```

In PowerShell, call `curl.exe` instead of `curl`, or use a client such as
Postman or Insomnia.

### 7. Create the first administrator

Public sign-up only creates students, and user management requires the
administrator role. Promote the first account directly in the database:

```sql
UPDATE users SET user_role_id = 1, token_version = token_version + 1 WHERE username = '<your-username>';
```

Log in again to get a token with the updated role. Adding 1 to `token_version`
invalidates the tokens already issued; do the same whenever you change a role
or password directly in the database.

## Database and migrations

The database structure is versioned with Flyway, in
[`src/main/resources/db/migration`](src/main/resources/db/migration).
Migrations run automatically every time the application starts, before
Hibernate validates the entities (`ddl-auto=validate`).

| Migration | What it does |
|---|---|
| `V1__criar_tabelas.sql` | Creates the 15 tables, indexes and foreign keys |
| `V2__inserir_dados_de_referencia.sql` | Knowledge areas, subjects, topics, states, cities, addresses, institutions, entrance exams and roles |
| `V3__corrigir_numero_do_endereco_da_coperve.sql` | Fixes an address whose number was stored as 0 |
| `V4__incluir_etapa_na_chave_unica_de_vestibular.sql` | Adds the stage to the unique key of `entrance_exam` |
| `V5__inserir_etapas_de_vestibular.sql` | Adds the missing stages (ENEM "2º Dia", second phases and PAS stages) |
| `V6__tornar_etapa_de_vestibular_obrigatoria.sql` | Makes `entrance_exam.stage` required |
| `V7__adicionar_estrutura_de_desempenho.sql` | Adds `mock_exam_has_question.is_correct`, `mock_exam.answered_count` and the `mock_exam_subject_result` table |
| `V8__calcular_desempenho_dos_simulados_existentes.sql` | Freezes the grading of answers already given and recomputes, on the server, the results of mock exams already finished |
| `V9__remover_redundancias_e_reforcar_integridade.sql` | Drops two redundant indexes and the `mock_exam_subject_result` table (the report is now computed); adds the topic-OR-subject `CHECK` on `question` and the composite foreign key that ensures the selected option belongs to the linked question |

Rules for changing the database:

- **Never edit a migration that has already been applied.** Flyway stores a
  checksum of each file and refuses to start the application if one changes.
- Every change goes in a new file with the next version
  (e.g. `V7__add_column_x.sql`).
- If a migration fails, the application does not start and the log shows the
  database error and the SQL line.

To check which version the database is at:

```sql
SELECT version, description, installed_on, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

Databases created before Flyway was adopted already had the equivalent of V1
and V2. That is why the project sets `spring.flyway.baseline-on-migrate=true`
with `baseline-version=2`: on those databases Flyway records version 2 as the
starting point and applies only the later migrations. An empty database is not
affected and receives every migration from V1.

## Endpoints

Full documentation for every endpoint — request body, responses, status codes
and a cURL example — is available in Swagger UI at
`http://localhost:8080/swagger-ui.html` while the application is running, and
in production at `https://api-pontuo.onrender.com/swagger-ui.html`. To
call protected routes from it, log in, click **Authorize** and paste the
`accessToken`. The specification lives in
[`src/main/resources/static/openapi.yaml`](src/main/resources/static/openapi.yaml)
and is also served at `/openapi.yaml`; when adding or changing an endpoint,
update that file (`OpenApiSpecTest` fails if a route is missing).

Every resource follows the same CRUD pattern:

| Method | Route | Response |
|---|---|---|
| `GET` | `/api/<resource>` | Paginated list, with optional filters |
| `GET` | `/api/<resource>/{id}` | A single record, or `404` |
| `POST` | `/api/<resource>` | `201` with the created record |
| `PUT` | `/api/<resource>/{id}` | Updated record |
| `DELETE` | `/api/<resource>/{id}` | `204` |

| Resource | Route | List filters | `search` looks in |
|---|---|---|---|
| States | `/api/states` | — | `name` |
| Cities | `/api/cities` | `stateId` | `name` |
| Addresses | `/api/addresses` | `cityId` | `street`, `neighborhood`, `complement` |
| Institutions | `/api/institutions` | `acronym` | `name`, `acronym` |
| Entrance exams | `/api/entrance-exams` | `institutionId`, `year` | `name`, `stage` |
| Knowledge areas | `/api/knowledge-areas` | — | `description` |
| Subjects | `/api/subjects` | `knowledgeAreaId` | `description` |
| Topics | `/api/topics` | `subjectId` | `description` |
| Questions | `/api/questions` | `entranceExamId`, `knowledgeAreaId`, `subjectId`, `topicId`, `difficulty` | `statement` |
| Answer options | `/api/answer-options` | `questionId` | `text` |
| Question images | `/api/question-images` | `questionId` | `subtitle` |
| Mock exams | `/api/mock-exams` | `userId` (students only list their own) | `name` |
| Mock exam questions | `/api/mock-exam-questions` | `mockExamId`, `questionId` | the question's `statement` |
| Users | `/api/users` | `userRoleId` | `username`, `email` |
| Roles | `/api/user-roles` | — | `description` |

When more than one filter is sent, only the first one in the table's order
applies — except on `/api/questions`, where every filter is applied together.
`search` is not part of that order: it always adds to the filter in use.

### Paging

Every listing (`GET /api/<resource>`) is paginated, on top of its filters:

| Parameter | Default | Notes |
|---|---|---|
| `page` | `1` | Page number, starting at 1; zero or negative is `400` |
| `limit` | `20` | Page size, from 1 to 100; outside that range is `400` |

Results are ordered by `id`, so a record never shows up on two pages. The
response is an envelope, not a bare list:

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

The performance routes and `GET /api/questions/draw` are not paginated.

### Search

Every listing, and `GET /api/questions/draw`, also takes `search`: a piece of
text, up to 100 characters, matched case-insensitively against the fields in
the last column of the table above. `?search=rio` on `/api/cities` returns
"Rio de Janeiro" and "Rio Branco". An empty value is ignored, and `%` and `_`
are matched literally, not as wildcards. On questions it never looks at the
`explanation`, which would let a student probe the answer key.

### Questions: filtering and drawing

Every filter `GET /api/questions` takes is combined with the others, so
`?entranceExamId=1&knowledgeAreaId=2` returns the questions of that entrance
exam in that knowledge area. Because a question is classified by topic **or**
by subject, `subjectId` and `knowledgeAreaId` match through both paths: the
question's own subject (or area) and the subject (or area) of its topic.

`GET /api/questions/draw` takes the same filters plus `size` (default 10, up to
100) and returns a shuffled list of questions — the mock exam is assembled on
the server, not by downloading the catalog to the client. When fewer questions
match than requested, it returns the ones that match.

### Students only get the answer key in the review

The answer key and the explanations reach students after finishing, through
`GET /api/mock-exams/{id}/review`. In the catalog, `rightAnswer` is only filled
in for administrators, who need it to review the content; for students the
field is left out of the JSON entirely. Explanations are also null in catalog,
option and image responses. In `/api/mock-exam-questions`, students receive
`correct` and the explanation with values only after finishing; administrators can review
them earlier. Grading is frozen when the answer is given (`is_correct`): if
an administrator fixes the answer key later, the student's history does not
change.

### Mock exams: lifecycle

| Step | Route | What happens |
|---|---|---|
| Create | `POST /api/mock-exams` | Body: `name`, `numQuestions`, `maxTime` and an optional `userId`. Without `userId`, the owner is the token's user; only administrators create mock exams for someone else. |
| Assemble | `POST /api/mock-exam-questions` | Links questions, up to `numQuestions`. Allowed before the start. |
| Start | `POST /api/mock-exams/{id}/start` | Sets `startedAt`. Questions can only be answered from here on. `409` if the owner has another mock exam in progress. |
| Answer | `POST` or `PUT /api/mock-exam-questions` | Body: `mockExamId`, `questionId`, `answerOptionId`. The server records `answeredAt` and the grading; a null `answerOptionId` clears the answer. |
| Finish | `POST /api/mock-exams/{id}/finish` | Computes and stores `answeredCount`, `correctCount` and `accuracy`, locks the mock exam and returns the report. |
| Read the report | `GET /api/mock-exams/{id}/result` | Mock exam and accuracy per subject, computed from the answers (empty list before finishing). Each subject has the same format as `/api/performance/me/subjects`. |
| Review | `GET /api/mock-exams/{id}/review` | Questions in exam order, each with the chosen option, the grading, the `explanation`, the images and every option with `rightAnswer`. `409` before finishing. |

Rules:

- `accuracy` is `correctCount / numQuestions`, as a percentage with two
  decimals: a blank question, or one that was never linked, counts as wrong.
  In the per-subject report the total is the number of linked questions of
  that subject.
- A question's subject is its topic's subject or, without a topic, the
  question's own subject. It is a single rule, computed on the fly from the
  current classification: if an administrator reclassifies a question, the
  report, the per-subject analysis and the evolution change together. The
  database ensures a question has a topic OR a subject (`CHECK`).
- Each student has one mock exam in progress at a time, so they cannot open
  another one with the same questions and see the answer key during the exam.
  Finishing the first one, or its deadline passing, releases the next.
- Once finished, the mock exam and its answers do not change: `PUT` and
  `DELETE` on its questions and `PUT` on the mock exam return `409`. Deleting
  the mock exam is still allowed and removes its answers too.
- The deadline is `startedAt + maxTime`. `maxTime` cannot change after the
  start. After the deadline, creating, changing or deleting question links and
  editing the mock exam return `409`. `finish` remains available and records
  `finishedAt` at the deadline even if called later. There is no background
  finalization job.
- The database ensures the selected option belongs to the answered question.
  For the same reason, an option already selected in a mock exam cannot be
  moved to another question (`409`).
- `startedAt`, `finishedAt`, `correctCount` and `accuracy` are no longer
  accepted in the body; if sent, they are ignored.
- Students only read and change their own mock exams and answers (`403` for
  someone else's). Administrators access all of them.

### Student performance

Computed from finished mock exams only. Every route exists under
`/api/performance/me/...` (the token's owner) and
`/api/performance/users/{userId}/...` (administrators only).

| Route | Returns | Filters besides `from` and `to` |
|---|---|---|
| `/overview` | Finished mock exams, questions, answered, correct, accuracy and average duration in minutes | — |
| `/knowledge-areas` | Accuracy by knowledge area | `entranceExamId` |
| `/subjects` | Accuracy by subject | `entranceExamId`, `knowledgeAreaId` |
| `/topics` | Accuracy by topic (only questions classified by topic) | `entranceExamId`, `subjectId` |
| `/difficulty` | Accuracy by difficulty (`id` is the level, 1 to 3) | `entranceExamId` |
| `/weak-topics` | Topics with the lowest accuracy | `entranceExamId`, `minQuestions` (default 5), `limit` (default 5, up to 50) |
| `/evolution` | Result of each mock exam in chronological order; with `subjectId`, the result in that subject | `subjectId` |

`from` and `to` are ISO dates (`2026-09-01`), inclusive, applied to the finish
date. In the overview and the overall evolution, accuracy is
`correct / numQuestions`; in the breakdowns it is `correct / linked questions`
of the group, since `numQuestions` is not split by subject.

Example of `GET /api/performance/me/subjects`:

```json
[
  { "id": 5, "description": "Biologia", "questions": 12, "answered": 11, "correct": 8, "accuracy": 66.67 },
  { "id": 7, "description": "Química", "questions": 8, "answered": 8, "correct": 3, "accuracy": 37.50 }
]
```

Error responses (messages are returned in Portuguese):

| Status | When | Body |
|---|---|---|
| `400` | Invalid request body, query parameter or path id (zero, negative or non-numeric) | One message per field or parameter: `{"stage": "stage é obrigatório"}`, `{"id": "id deve ser maior que zero"}` |
| `400` | Malformed JSON or field with the wrong type | `{"message": "..."}` |
| `401` | Missing, invalid, expired or revoked token, or one issued before an account change; or wrong login | `{"message": "..."}` |
| `403` | Role not allowed to access the resource, or record owned by another user | `{"message": "..."}` |
| `404` | Record or related record not found, or unknown route | `{"message": "Address não encontrado: id=99"}` |
| `405` | HTTP method not accepted by the route | `{"message": "..."}` listing the accepted methods, plus the `Allow` header |
| `409` | Business rule violated (e.g. username already taken, mock exam already finished) or record still in use (e.g. deleting a question that is in a mock exam) | `{"message": "..."}` |
| `415` | `Content-Type` other than `application/json` | `{"message": "..."}` |
| `500` | Unexpected server error (details go to the log, not the response) | `{"message": "Erro interno inesperado. Tente novamente mais tarde."}` |

## Authentication and security

The API uses no session or cookie: each request is identified by the
`Authorization: Bearer <token>` header. Tokens are signed with HS256 and
passwords are stored with BCrypt.

### Authentication endpoints

| Method | Route | Access | Description |
|---|---|---|---|
| `POST` | `/api/auth/register` | public | Creates an account. The role is always `Estudante`, set by the server. `username` accepts unaccented letters, digits, dots, hyphens and underscores. |
| `POST` | `/api/auth/login` | public | Takes `username` (username or email) and `password`; returns the token. |
| `POST` | `/api/auth/logout` | authenticated | Invalidates the token used in the request. |
| `GET` | `/api/auth/me` | authenticated | Data of the user who owns the token. |

Login response:

```json
{
  "tokenType": "Bearer",
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "expiresIn": 7200,
  "user": { "id": 1, "username": "maria", "userRole": { "id": 2, "description": "Estudante" } }
}
```

### Route protection

No `/api/**` route responds without a token, except `login` and `register`.

| Route | Student | Administrator |
|---|---|---|
| `GET` on the catalog (states, cities, addresses, institutions, entrance exams, knowledge areas, subjects, topics, questions, answer options, images) | read | read |
| `POST`/`PUT`/`PATCH`/`DELETE` on the catalog | denied (403) | allowed |
| `/api/mock-exams/**`, `/api/mock-exam-questions/**` | CRUD on their own mock exams (403 on others') | CRUD on all |
| `/api/performance/me/**` | own performance | own performance |
| `/api/performance/users/**` | denied (403) | any user's performance |
| `/api/users/**`, `/api/user-roles/**` | denied (403) | allowed |

Permissions come from the user's role (`user_role`). Its description is
normalized into an authority (`Administrador` becomes `ROLE_ADMINISTRADOR`) and
stored in the token's `roles` claim.

### Configuration

| Property | Description |
|---|---|
| `security.jwt.secret` | HS256 key, taken from `JWT_SECRET` |
| `security.jwt.issuer` | Issuer written to and validated in the token (`api-pontuo`) |
| `security.jwt.expiration-minutes` | Token lifetime in minutes (default: 120) |
| `security.cors.allowed-origins` | Origins allowed by CORS, taken from `CORS_ALLOWED_ORIGINS` |
| `storage.r2.*` | Cloudflare R2 bucket for question images, taken from the `R2_*` variables |

### CORS

A browser blocks calls from a frontend on another origin unless the API allows
it, so the allowed origins are configured in `security.cors.allowed-origins`.
The default (`http://localhost:*,http://127.0.0.1:*`) covers the React dev
server on any port (Vite uses 5173 and Create React App 3000, and both move to
another port when that one is taken); in production point
`CORS_ALLOWED_ORIGINS` at the app's domain.

Allowed methods are `GET`, `POST`, `PUT`, `PATCH`, `DELETE` and `OPTIONS`, and
allowed headers are `Authorization`, `Content-Type` and `Accept`. Preflight
(`OPTIONS`) is answered before the authorization rules, so it needs no token.
Credentials are not allowed, because the identity comes from the
`Authorization` header and not from a cookie.

### Image upload

Question image files live in a Cloudflare R2 bucket and never pass through
the API. The frontend:

1. Calls `POST /api/question-images/upload-url` with the file's `contentType`
   and `size`, and gets back a signed `uploadUrl` valid for 10 minutes.
2. Sends the file with `PUT` to `uploadUrl`, with the returned `headers`.
3. Registers the image with `POST /api/question-images`, using the returned `url`.

The signature covers the file type and size, so R2 rejects a different file.
Accepted types are PNG, JPEG, WebP and GIF, up to 5 MB. Deleting an image, or
changing its `url`, also deletes the old file from the bucket; deleting a
question does the same for its images.

The API only registers the `url` of a file in its own bucket, and any other
address returns `409`. Without the `R2_*` variables, the `url` just has to be
`https`.

The browser sends the `PUT` straight to R2, so the bucket needs its own CORS
policy (R2 > bucket > Settings > CORS Policy):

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

Change `http://localhost:5173` to the port React runs on locally.

### How logout works

A JWT is self-contained, so discarding it on the client would not invalidate
it on the server. Logout stores the token's `jti` in a revocation list that is
checked on every request until the token expires.

This list is kept in memory: it is lost when the application restarts and is
not shared between instances. To run on more than one server, replace
`TokenRevocationService` with shared storage, such as Redis or a database
table.

### Account changes

The token holds the user's id and the account version (`users.token_version`),
both checked against the database on every request. Updating a user with
`PUT /api/users/{id}` adds 1 to that version, so the tokens they already had
get `401`, and so do the tokens of a deleted account.

## Tests

Tests are automated with JUnit, Mockito and MockMvc. To run the suite:

```bash
./mvnw test
```

| Type | What it covers | Needs a database? |
|---|---|---|
| Unit | Services, security (JWT, revocation), error handling and DTO validation | No |
| Web (`@WebMvcTest`) | Role permissions, sign-up/login/logout flow and controller responses | No |
| Repository (`@DataJpaTest`) | Database queries and constraints | Yes |
| Integration (`@SpringBootTest`) | Full application context and mock exam rules | Yes |

Database tests use the MariaDB configured in `application.properties` and roll
back everything they write at the end of each test. When there is no MariaDB on
`localhost:3306`, they are skipped instead of failing.

## Continuous integration

The [`.github/workflows/ci.yml`](.github/workflows/ci.yml) workflow runs on
every push to `main` and on pull requests. It starts an empty MariaDB, applies
the migrations and runs `./mvnw -B verify`, database tests included.

## Project structure

```
src/main/java/com/pontuo/api_pontuo
├── config        # SecurityConfig: access rules, CORS, JWT and BCrypt
├── controller    # REST endpoints
├── dto           # Request and response records, with validation
├── entity        # JPA entities
├── exception     # Global error handling
├── repository    # Spring Data repositories
├── security      # Token issuing, validation and revocation
└── service       # Business rules
src/main/resources
├── application.properties
└── db/migration  # Flyway migrations
src/test/java/com/pontuo/api_pontuo
└── ...           # Tests mirroring the packages above, plus helpers in support/
```

## Design patterns

The project uses the same patterns explored in DIO's
[Explorando Padrões de Projetos na Prática com Java](https://github.com/digitalinnovationone/lab-padroes-projeto-spring)
lab. Each package has a `package-info.java` describing the pattern behind it,
which also shows up in the generated Javadoc.

| Pattern | Where | How it shows up |
|---|---|---|
| **Singleton** | `service`, `controller`, `security`, `config` | Every component (`@Service`, `@RestController`, `@Component`, `@Bean`) is a singleton-scoped bean: the container creates one instance and injects it through the constructor. No static field and no `getInstance()`, which keeps the classes testable with mocks. |
| **Repository** | [`repository`](src/main/java/com/pontuo/api_pontuo/repository) | Each interface extends `JpaRepository` and exposes queries in domain terms (`findByUsername`, `existsByEmail`). Spring Data generates the implementation at runtime. |
| **Facade** | [`controller`](src/main/java/com/pontuo/api_pontuo/controller) | Each controller exposes one simple route and hides the service, the repositories, request validation and DTO ↔ entity conversion from the client. Documented example: [`AddressController`](src/main/java/com/pontuo/api_pontuo/controller/AddressController.java). |
| **Strategy** | [`security`](src/main/java/com/pontuo/api_pontuo/security) | Spring Security extension points defined as interfaces: `AppUserDetailsService` (`UserDetailsService`), `RevokedTokenValidator` and `TokenVersionValidator` (`OAuth2TokenValidator<Jwt>`) and the `PasswordEncoder` picked in a single `@Bean`. Callers depend on the interface, not on the implementation. |

One difference from the lab: there, Strategy is also applied to the business
layer (`ClienteService` + `ClienteServiceImpl`). Here each domain has a single
implementation, and controllers inject the concrete service class. If a domain
ever needs more than one variation of a rule, the move is to extract the
interface and push the current implementation into `service/impl`, with no
change to the controllers beyond the injected type.

The lab also uses a facade over an external integration (ViaCEP, through
OpenFeign) to fill addresses from a postal code. This API consumes no external
services: addresses are already loaded by the migrations.

## Known limitations

- The API enforces the deadline on writes, but finalization still requires a
  `finish` request; there is no background job.
- Time spent on each question is not recorded yet; duration only exists for
  the whole mock exam.
- There is no rate limiting or temporary lockout after failed login attempts.
- There is no refresh token: when the token expires, the user must log in
  again.
