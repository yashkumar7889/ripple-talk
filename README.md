# Ripple Talk — Real-Time Chat API

A production-ready real-time messaging backend built with **Spring Boot 3**, **WebSocket / STOMP**, **MySQL**, and **Redis**. Supports one-to-one private messaging and group chats with up to 256 members, JWT-based authentication, token-bucket rate limiting, and live presence tracking.

---

## Table of Contents

1. [Features](#features)
2. [Technology Stack](#technology-stack)
3. [Architecture](#architecture)
   - [System Overview](#system-overview)
   - [Layer Breakdown](#layer-breakdown)
   - [Request Flow — REST](#request-flow--rest)
   - [Request Flow — WebSocket](#request-flow--websocket)
   - [Database Schema](#database-schema)
   - [Security Model](#security-model)
   - [Rate Limiting](#rate-limiting)
   - [Presence System](#presence-system)
4. [Project Structure](#project-structure)
5. [API Reference](#api-reference)
   - [Authentication](#authentication-apiv1auth)
   - [Messages](#messages-apiv1messages)
   - [Groups](#groups-apiv1groups)
   - [WebSocket Events](#websocket-events)
6. [Running Locally](#running-locally)
   - [Prerequisites](#prerequisites)
   - [1. Clone the Repository](#1-clone-the-repository)
   - [2. Set Up MySQL](#2-set-up-mysql)
   - [3. Start Redis](#3-start-redis)
   - [4. Configure Environment](#4-configure-environment)
   - [5. Build and Run](#5-build-and-run)
   - [6. Verify the Application](#6-verify-the-application)
7. [Running with Docker Compose](#running-with-docker-compose)
8. [Running Tests](#running-tests)
9. [Environment Variables](#environment-variables)
10. [API Versioning](#api-versioning)
11. [WebSocket Client Example](#websocket-client-example)
12. [Contributing](#contributing)

---

## Features

- **One-to-one private messaging** — real-time delivery via personal WebSocket queues
- **Group messaging** — pub/sub broadcast to all group members simultaneously
- **Typing indicators** — ephemeral in-memory events, zero database writes
- **Read receipts** — per-message delivery and read tracking
- **Message editing and deletion** — delete for self or delete for everyone
- **Reply threading** — reply to any message with a parent reference
- **JWT authentication** — access tokens (15 min) with refresh token rotation (7 days)
- **Account lockout** — 5 failed login attempts triggers a 15-minute lockout
- **Token-bucket rate limiting** — three independent tiers via Bucket4j
- **Presence tracking** — online/offline/away/busy status via Redis TTL
- **Group management** — roles (OWNER, ADMIN, MEMBER), invite links, member limits
- **API versioning** — URL-based versioning (`/api/v1/`)
- **OpenAPI 3 / Swagger UI** — fully documented and interactive at `/swagger-ui.html`

---

## Technology Stack

| Component | Technology | Version |
|---|---|---|
| Language | Java | 17 (LTS) |
| Framework | Spring Boot | 3.2.0 |
| Real-time | WebSocket + STOMP (SockJS) | Spring WebSocket |
| Security | Spring Security + JWT (jjwt) | 0.12.3 |
| Database | MySQL      | 8.0 |
| ORM | Spring Data JPA / Hibernate | 6.x |
| Cache / Presence | Redis (Lettuce client) | 7.x |
| Rate Limiting | Bucket4j | 8.7.0 |
| API Docs | SpringDoc OpenAPI 3 | 2.3.0 |
| Build | Maven | 3.8+ |
| Testing | JUnit 5, Mockito, Testcontainers | — |

---

## Architecture

### System Overview

```
┌─────────────────────────────────────────────────────────────────┐
│                          CLIENT                                  │
│              (Browser / Mobile / Desktop App)                    │
└──────────────────────┬──────────────────────┬───────────────────┘
                       │ HTTP REST             │ WebSocket (STOMP)
                       │ /api/v1/**            │ /ws-chat
                       ▼                       ▼
┌─────────────────────────────────────────────────────────────────┐
│                      SPRING BOOT APPLICATION                     │
│                                                                  │
│  ┌───────────────────────────────────────────────────────────┐  │
│  │  Security Filter Chain                                     │  │
│  │  RateLimitingFilter → JwtAuthFilter → SecurityContext     │  │
│  └───────────────────────────────────────────────────────────┘  │
│                                                                  │
│  ┌─────────────────┐   ┌──────────────────────────────────────┐ │
│  │  REST Controllers│   │  WebSocket Controllers               │ │
│  │  AuthController  │   │  ChatWebSocketController             │ │
│  │  MessageController│  │  @MessageMapping handlers            │ │
│  │  GroupController │   └──────────────────────────────────────┘ │
│  └────────┬─────────┘                     │                     │
│           │                               │                     │
│  ┌────────▼───────────────────────────────▼──────────────────┐  │
│  │  Service Layer                                             │  │
│  │  AuthService  MessageService  GroupService  PresenceService│  │
│  └────────┬──────────────┬───────────────────────────────────┘  │
│           │              │                                       │
│  ┌────────▼──────┐  ┌───▼──────────────────────────────────┐   │
│  │    MySQL      │  │  Redis                               │   │
│  │  (JPA Repos)  │  │  Presence TTL + Rate Limit Buckets   │   │
│  └───────────────┘  └──────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────┘
```

### Layer Breakdown

```
com.rippletalk
│
├── config/                  Configuration beans
│   ├── ApiVersionConstants   URL version prefix constants
│   ├── ApiVersionConfig      MVC redirects for /api root
│   ├── OpenApiConfig         Swagger / OpenAPI 3 setup
│   ├── RedisConfig           RedisTemplate serialisation
│   ├── SecurityConfig        Filter chain, CORS, BCrypt
│   └── WebSocketConfig       STOMP broker, JWT interceptor
│
├── controller/              Entry points
│   ├── AuthController        POST /api/v1/auth/**
│   ├── MessageController     GET/PATCH/DELETE /api/v1/messages/**
│   ├── GroupController       /api/v1/groups/**
│   └── ChatWebSocketController  @MessageMapping handlers
│
├── service/                 Business logic
│   ├── AuthService           Register, login, refresh, logout
│   ├── MessageService        Send, read, edit, delete, history
│   ├── GroupService          Create, members, roles, invites
│   ├── PresenceService       Online tracking via Redis TTL
│   └── RateLimiterService    Token-bucket rate limiting
│
├── security/                Authentication
│   ├── JwtService            Token generation and validation
│   ├── JwtAuthenticationFilter  Bearer token extraction per request
│   └── CustomUserDetailsService  Loads UserDetails from DB
│
├── filter/
│   └── RateLimitingFilter    Servlet filter — checks Bucket4j
│
├── model/                   JPA entities
│   ├── User
│   ├── Message
│   ├── Group
│   └── RefreshToken
│
├── repository/              Spring Data JPA interfaces
├── dto/request/             Validated inbound payloads
├── dto/response/            Outbound response shapes
└── exception/               Custom exceptions + global handler
```

### Request Flow — REST

```
Incoming HTTP Request
        │
        ▼
RateLimitingFilter
  checks Bucket4j token for the client IP / user ID
  → 429 Too Many Requests if bucket empty
        │
        ▼
JwtAuthenticationFilter
  extracts Bearer token from Authorization header
  validates signature, expiry, and type claim
  populates SecurityContextHolder
        │
        ▼
Spring Security AuthorizationFilter
  verifies the authenticated principal has access
  to the requested path and method
        │
        ▼
Controller
  deserialises request body via @Valid
  delegates to service layer
        │
        ▼
Service (inside @Transactional)
  executes business logic
  interacts with repositories and Redis
  pushes real-time events via SimpMessagingTemplate
        │
        ▼
JSON Response
```

### Request Flow — WebSocket

```
Client connects to ws://host/ws-chat (SockJS upgrade)
        │
        ▼
STOMP CONNECT frame arrives
        │
        ▼
ChannelInterceptor.preSend()
  extracts Bearer token from STOMP Authorization header
  validates JWT, calls accessor.setUser(authentication)
  → session is bound to the authenticated principal
        │
        ▼
Client subscribes to destinations:
  /user/queue/messages       ← private messages
  /topic/group/{groupId}     ← group messages
  /user/queue/receipts       ← delivery/read receipts
  /user/queue/typing         ← typing indicators (private)
  /topic/presence/{userId}   ← presence updates
        │
        ▼
Client sends STOMP SEND to /app/chat.private or /app/chat.group/{id}
        │
        ▼
@MessageMapping method in ChatWebSocketController
  rate limit check (per user, MESSAGE tier)
  delegates to MessageService
        │
        ▼
MessageService
  persists Message entity to MySQL
  calls broker.convertAndSend[ToUser]() once
        │
        ▼
Spring in-memory STOMP broker
  fans out to all subscribers of the destination
```

### Database Schema

```
┌──────────────────────┐       ┌───────────────────────┐
│         users         │       │        groups          │
├──────────────────────┤       ├───────────────────────┤
│ id (UUID PK)         │       │ id (UUID PK)           │
│ username (UNIQUE)    │       │ name                   │
│ email (UNIQUE)       │  ┌───▶│ created_by (FK→users)  │
│ phone_number         │  │    │ max_members            │
│ password_hash        │  │    │ messages_only_admins   │
│ display_name         │  │    │ invite_link (UNIQUE)   │
│ status               │  │    │ invite_link_expires_at │
│ last_seen            │  │    │ is_active              │
│ failed_login_attempts│  │    └───────────┬───────────┘
│ locked_until         │  │                │
└──────────┬───────────┘  │    ┌───────────▼───────────┐
           │              │    │     group_members       │
           │              │    ├───────────────────────┤
           │              │    │ group_id (FK)          │
           │              │    │ user_id  (FK)          │
           │              │    └───────────────────────┘
           │
           │    ┌──────────────────────────────────────┐
           │    │           messages                    │
           │    ├──────────────────────────────────────┤
           └───▶│ id (UUID PK)                         │
                │ sender_id    (FK→users)               │
                │ recipient_id (FK→users, nullable)     │
                │ group_id     (FK→groups, nullable)    │
                │ conversation_id  [INDEXED]            │
                │ content                               │
                │ message_type                          │
                │ status                               │
                │ reply_to_id  (FK→messages, nullable) │
                │ is_deleted                           │
                │ deleted_for_everyone                 │
                │ created_at   [INDEXED]               │
                │ edited_at                            │
                └──────────────────────────────────────┘

┌──────────────────────────────────────┐
│          refresh_tokens               │
├──────────────────────────────────────┤
│ id (UUID PK)                         │
│ user_id    (FK→users)               │
│ token      (UNIQUE)                  │
│ expires_at                           │
│ device_info                          │
│ ip_address                           │
│ is_revoked                           │
└──────────────────────────────────────┘
```

**Key indexes:**
- `messages.conversation_id` — primary query path for history retrieval
- `messages.created_at` — supports `ORDER BY created_at DESC`
- `messages.sender_id` — queries by sender
- `users.username`, `users.email` — fast login lookup

### Security Model

```
┌─────────────────────────────────────────────────────────┐
│                    JWT Access Token                      │
│                                                         │
│  Algorithm : HS256                                      │
│  Expiry    : 15 minutes                                 │
│  Claims    : userId, username, email, roles, type       │
│  Usage     : Authorization: Bearer <token>              │
└─────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────┐
│                   Refresh Token                         │
│                                                         │
│  Format    : UUID stored in refresh_tokens table        │
│  Expiry    : 7 days                                     │
│  Rotation  : old token revoked on every refresh call    │
│  Per-device: each login creates an independent token    │
└─────────────────────────────────────────────────────────┘

Password policy:
  • Minimum 8 characters
  • At least one uppercase letter
  • At least one lowercase letter
  • At least one digit
  • At least one special character (@#$%^&+=!)
  • Hashed with BCrypt (strength 12)

Account lockout:
  • 5 consecutive wrong passwords → locked for 15 minutes
  • Counter reset on successful login
```

### Rate Limiting

Three independent token-bucket tiers (per-IP for auth, per-user for others):

| Tier | Endpoints | Capacity | Refill |
|---|---|---|---|
| AUTH | `POST /api/v1/auth/**` | 5 requests | per 60 seconds |
| MESSAGE | `POST /app/chat.**`, `GET /api/v1/messages/**` | 100 requests | per 60 seconds |
| API | All other `/api/v1/**` | 200 requests | per 60 seconds |

Every response includes:
- `X-Rate-Limit-Remaining` — tokens left in the current window
- `X-Rate-Limit-Retry-After-Seconds` — seconds until refill when blocked

### Presence System

User online/offline state is tracked in Redis using TTL-based keys:

```
Key   : presence:{userId}
Value : "ONLINE" | "OFFLINE" | "AWAY" | "BUSY"
TTL   : 5 minutes (auto-refreshed every 2 minutes by a scheduler)
```

- **Connect** → `SessionConnectedEvent` → key written with TTL, ONLINE broadcast
- **Disconnect** → `SessionDisconnectEvent` → key deleted, OFFLINE broadcast
- **Crash recovery** → key expires automatically after 5 minutes if no refresh

---

## Project Structure

```
ripple-talk/
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/com/rippletalk/
    │   │   ├── RippleTalkApplication.java
    │   │   ├── config/
    │   │   │   ├── ApiVersionConfig.java
    │   │   │   ├── ApiVersionConstants.java
    │   │   │   ├── OpenApiConfig.java
    │   │   │   ├── RedisConfig.java
    │   │   │   ├── SecurityConfig.java
    │   │   │   └── WebSocketConfig.java
    │   │   ├── controller/
    │   │   │   ├── AuthController.java
    │   │   │   ├── ChatWebSocketController.java
    │   │   │   ├── GroupController.java
    │   │   │   └── MessageController.java
    │   │   ├── dto/
    │   │   │   ├── request/
    │   │   │   │   ├── CreateGroupRequest.java
    │   │   │   │   ├── LoginRequest.java
    │   │   │   │   ├── RefreshTokenRequest.java
    │   │   │   │   ├── RegisterRequest.java
    │   │   │   │   └── SendMessageRequest.java
    │   │   │   └── response/
    │   │   │       ├── AuthResponse.java
    │   │   │       ├── GroupResponse.java
    │   │   │       └── MessageResponse.java
    │   │   ├── exception/
    │   │   │   ├── ErrorResponse.java
    │   │   │   ├── ForbiddenException.java
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   └── NotFoundException.java
    │   │   ├── filter/
    │   │   │   └── RateLimitingFilter.java
    │   │   ├── model/
    │   │   │   ├── Group.java
    │   │   │   ├── Message.java
    │   │   │   ├── RefreshToken.java
    │   │   │   └── User.java
    │   │   ├── repository/
    │   │   │   ├── GroupRepository.java
    │   │   │   ├── MessageRepository.java
    │   │   │   ├── RefreshTokenRepository.java
    │   │   │   └── UserRepository.java
    │   │   ├── security/
    │   │   │   ├── CustomUserDetailsService.java
    │   │   │   ├── JwtAuthenticationFilter.java
    │   │   │   └── JwtService.java
    │   │   └── service/
    │   │       ├── AuthService.java
    │   │       ├── GroupService.java
    │   │       ├── MessageService.java
    │   │       ├── PresenceService.java
    │   │       └── RateLimiterService.java
    │   └── resources/
    │       ├── application.yml
    │       └── application-test.yml
    └── test/
        └── java/com/rippletalk/
            ├── RippleTalkApplicationTest.java
            ├── testutil/
            │   ├── BaseIntegrationTest.java
            │   └── TestDataFactory.java
            ├── unit/
            │   ├── filter/RateLimitingFilterTest.java
            │   ├── model/UserModelTest.java
            │   ├── security/JwtServiceTest.java
            │   └── service/
            │       ├── AuthServiceTest.java
            │       ├── GroupServiceTest.java
            │       ├── MessageServiceTest.java
            │       ├── PresenceServiceTest.java
            │       └── RateLimiterServiceTest.java
            └── integration/
                ├── EndToEndJourneyTest.java
                ├── auth/AuthWorkflowTest.java
                ├── group/GroupManagementWorkflowTest.java
                ├── messaging/
                │   ├── GroupMessageWorkflowTest.java
                │   └── PrivateMessageWorkflowTest.java
                ├── ratelimit/RateLimitWorkflowTest.java
                ├── repository/RepositoryWorkflowTest.java
                └── security/SecurityWorkflowTest.java
```

---

## API Reference

All REST endpoints are versioned under `/api/v1/`. The full interactive specification is available at `http://localhost:8080/swagger-ui.html` once the application is running.

### Authentication `/api/v1/auth`

> All auth endpoints are public — no Bearer token required.

#### Register

```
POST /api/v1/auth/register
Content-Type: application/json
```

**Request body:**
```json
{
  "username":    "alice_smith",
  "email":       "alice@example.com",
  "phoneNumber": "+12025551234",
  "password":    "Str0ng@Pass!",
  "displayName": "Alice Smith"
}
```

**Response `201 Created`:**
```json
{
  "accessToken":  "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "550e8400-e29b-41d4-a716-446655440000",
  "tokenType":    "Bearer",
  "expiresIn":    900,
  "userId":       "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "username":     "alice_smith",
  "displayName":  "Alice Smith"
}
```

**Error responses:** `400` duplicate email/username · `422` validation failed

---

#### Login

```
POST /api/v1/auth/login
Content-Type: application/json
```

**Request body:**
```json
{
  "identifier": "alice_smith",
  "password":   "Str0ng@Pass!"
}
```

> `identifier` accepts either username or email address.

**Response `200 OK`:** same shape as register response

**Error responses:** `401` invalid credentials · `423` account locked

---

#### Refresh Token

```
POST /api/v1/auth/refresh
Content-Type: application/json
```

**Request body:**
```json
{
  "refreshToken": "550e8400-e29b-41d4-a716-446655440000"
}
```

**Response `200 OK`:** new token pair (old refresh token is revoked)

**Error responses:** `400` token expired / revoked / unknown

---

#### Logout

```
POST /api/v1/auth/logout
Authorization: Bearer <accessToken>
Content-Type: application/json
```

**Request body:**
```json
{
  "refreshToken": "550e8400-e29b-41d4-a716-446655440000"
}
```

**Response `204 No Content`**

---

#### Logout All Devices

```
POST /api/v1/auth/logout-all
Authorization: Bearer <accessToken>
```

**Response `204 No Content`** — all refresh tokens for the user are revoked

---

### Messages `/api/v1/messages`

> All message endpoints require `Authorization: Bearer <accessToken>`.

#### Get Conversation History

```
GET /api/v1/messages/conversation/{userId}?page=0&size=50&sort=createdAt,DESC
Authorization: Bearer <accessToken>
```

**Response `200 OK`:**
```json
{
  "content": [
    {
      "id":               "msg-uuid",
      "conversationId":   "user-a-id_user-b-id",
      "senderId":         "user-a-id",
      "senderUsername":   "alice_smith",
      "senderDisplayName":"Alice Smith",
      "recipientId":      "user-b-id",
      "content":          "Hello!",
      "messageType":      "TEXT",
      "status":           "READ",
      "edited":           false,
      "deleted":          false,
      "deletedForEveryone": false,
      "readBy":           [],
      "createdAt":        "2024-01-15T10:30:00Z",
      "editedAt":         null
    }
  ],
  "totalElements": 42,
  "totalPages":    1,
  "size":          50,
  "number":        0
}
```

---

#### Edit a Message

```
PATCH /api/v1/messages/{messageId}
Authorization: Bearer <accessToken>
Content-Type: application/json
```

**Request body:**
```json
{
  "content": "Updated message text"
}
```

**Response `200 OK`:** updated `MessageResponse` with `"edited": true`

**Error responses:** `403` not the sender · `404` message not found

---

#### Delete a Message

```
DELETE /api/v1/messages/{messageId}?everyone=false
Authorization: Bearer <accessToken>
```

| `everyone` | Effect |
|---|---|
| `false` (default) | Soft-delete for the caller only |
| `true` | Replaces content with `[This message was deleted]` for all participants |

**Response `204 No Content`**

**Error responses:** `403` not the sender · `404` message not found

---

### Groups `/api/v1/groups`

> All group endpoints require `Authorization: Bearer <accessToken>`.

#### Create Group

```
POST /api/v1/groups
Authorization: Bearer <accessToken>
Content-Type: application/json
```

**Request body:**
```json
{
  "name":                "Backend Team",
  "description":         "Engineering discussion",
  "memberIds":           ["uid-bob", "uid-charlie"],
  "messagesOnlyAdmins":  false
}
```

**Response `201 Created`:** `GroupResponse` with creator as OWNER

---

#### Get Group

```
GET /api/v1/groups/{groupId}
Authorization: Bearer <accessToken>
```

**Response `200 OK`:** `GroupResponse` with member list and role map

**Error responses:** `403` not a member · `404` not found

---

#### Add Member

```
POST /api/v1/groups/{groupId}/members/{userId}
Authorization: Bearer <accessToken>
```

**Response `204 No Content`** — requires ADMIN or OWNER role

---

#### Remove Member

```
DELETE /api/v1/groups/{groupId}/members/{userId}
Authorization: Bearer <accessToken>
```

**Response `204 No Content`** — admins can remove others; any member can remove themselves

---

#### Promote to Admin

```
POST /api/v1/groups/{groupId}/admins/{userId}
Authorization: Bearer <accessToken>
```

**Response `204 No Content`** — requires OWNER or ADMIN role

---

#### Leave Group

```
DELETE /api/v1/groups/{groupId}/leave
Authorization: Bearer <accessToken>
```

**Response `204 No Content`** — if OWNER leaves, ownership transfers to next member

---

#### Get Group Message History

```
GET /api/v1/groups/{groupId}/messages?page=0&size=50
Authorization: Bearer <accessToken>
```

**Response `200 OK`:** paginated `MessageResponse` list (same shape as private history)

---

#### Generate Invite Link

```
POST /api/v1/groups/{groupId}/invite-link
Authorization: Bearer <accessToken>
```

**Response `200 OK`:**
```json
{
  "inviteLink":          "a3f9b2c1d8e4",
  "inviteLinkExpiresAt": "2024-01-16T10:00:00Z"
}
```

Requires ADMIN or OWNER role. Link is valid for 24 hours.

---

#### Join via Invite Link

```
POST /api/v1/groups/join/{inviteCode}
Authorization: Bearer <accessToken>
```

**Response `204 No Content`**

**Error responses:** `400` expired / already member / group full · `404` code not found

---

### WebSocket Events

Connect to `ws://localhost:8080/ws-chat` using SockJS + STOMP. Pass the JWT in the STOMP `Authorization` header on CONNECT.

#### Client → Server (SEND to `/app/...`)

| Destination | Payload | Description |
|---|---|---|
| `/app/chat.private` | `SendMessageRequest` | Send a private 1-to-1 message |
| `/app/chat.group/{groupId}` | `SendMessageRequest` | Send a message to a group |
| `/app/chat.typing.private` | `{targetId, typing}` | Private typing indicator |
| `/app/chat.typing.group/{groupId}` | `{targetId, typing}` | Group typing indicator |
| `/app/chat.read` | `{messageId}` | Mark a message as read |
| `/app/chat.presence` | `{status}` | Update own presence status |

#### Server → Client (SUBSCRIBE to ...)

| Destination | Payload | Description |
|---|---|---|
| `/user/queue/messages` | `MessageResponse` | Incoming private messages |
| `/topic/group/{groupId}` | `MessageResponse` | Incoming group messages |
| `/user/queue/receipts` | `ReadReceipt` | Delivery and read receipts |
| `/user/queue/typing` | `TypingEvent` | Private typing indicators |
| `/topic/group/{groupId}/typing` | `TypingEvent` | Group typing indicators |
| `/topic/presence/{userId}` | `PresenceEvent` | Online/offline status changes |
| `/user/queue/edits` | `MessageResponse` | Real-time message edits |
| `/user/queue/deletions` | `DeletionEvent` | Real-time message deletions |
| `/user/queue/errors` | `ErrorPayload` | Server-side error notifications |

---

## Running Locally

### Prerequisites

Make sure the following are installed on your machine:

| Tool | Minimum Version | Check |
|---|---|---|
| JDK | 17 | `java -version` |
| Maven | 3.8 | `mvn -version` |
| MySQL      | 8.0 | `mysql --version` |
| Redis | 6 | `redis-cli --version` |
| Docker (optional) | 20 | `docker --version` |

---

### 1. Clone the Repository

```bash
git clone https://github.com/rippletalk/ripple-talk.git
cd ripple-talk
```

---

### 2. Set Up MySQL

Connect to MySQL and create the database and user:

```sql
-- Run these as the MySQL root user
CREATE DATABASE rippledb CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'rippleuser'@'%' IDENTIFIED BY 'ripplepassword';
GRANT ALL PRIVILEGES ON rippledb.* TO 'rippleuser'@'%';
FLUSH PRIVILEGES;
```

> Hibernate's `ddl-auto: update` will create all tables on first startup — no migration scripts needed for development.

> **Note:** MySQL requires `utf8mb4` character set for full Unicode support (including emoji). This is set in the `CREATE DATABASE` statement above.

**Start MySQL — Option A (Homebrew, macOS):**
```bash
brew install mysql
brew services start mysql
```

**Start MySQL — Option B (Docker):**
```bash
docker run -d --name ripple-mysql \
  -e MYSQL_DATABASE=rippledb \
  -e MYSQL_USER=rippleuser \
  -e MYSQL_PASSWORD=ripplepassword \
  -e MYSQL_ROOT_PASSWORD=rootpassword \
  -p 3306:3306 \
  mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
```

**Start MySQL — Option C (Linux):**
```bash
sudo apt install mysql-server
sudo systemctl start mysql
sudo mysql_secure_installation
```

Verify MySQL is running:
```bash
mysql -u rippleuser -p rippledb -e "SELECT 1;"
```

---

### 3. Start Redis

**Option A — Homebrew (macOS):**
```bash
brew install redis
brew services start redis
```

**Option B — Docker:**
```bash
docker run -d --name ripple-redis -p 6379:6379 redis:7-alpine
```

**Option C — Linux:**
```bash
sudo apt install redis-server
sudo systemctl start redis
```

Verify Redis is running:
```bash
redis-cli ping
# Expected output: PONG
```

---

### 4. Configure Environment

The application reads configuration from environment variables with sensible defaults for local development. You can either export them in your shell or create a `.env` file.

For local development, the defaults in `application.yml` already match the database credentials created in step 2, so no additional configuration is required unless you customised those values.

To override, export before running:
```bash
export DB_USERNAME=rippleuser
export DB_PASSWORD=ripplepassword
export REDIS_HOST=localhost
export REDIS_PORT=6379
export JWT_SECRET=$(openssl rand -hex 32)
```

> **Important:** always set a strong `JWT_SECRET` in any non-development environment.

---

### 5. Build and Run

**Build the project (skip tests for a quick start):**
```bash
mvn clean package -DskipTests
```

**Run the application:**
```bash
java -jar target/ripple-talk-1.0.0.jar
```

Or run directly through Maven:
```bash
mvn spring-boot:run
```

You should see output like:
```
2024-01-15 10:00:00 [main] INFO  c.r.RippleTalkApplication - Started RippleTalkApplication in 4.3 seconds
```

---

### 6. Verify the Application

**Health check:**
```bash
curl http://localhost:8080/actuator/health
# {"status":"UP"}
```

**Swagger UI** — open in your browser:
```
http://localhost:8080/swagger-ui.html
```

**Register a test user:**
```bash
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "username": "alice",
    "email": "alice@example.com",
    "password": "Str0ng@Pass!",
    "displayName": "Alice"
  }'
```

**Login:**
```bash
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{
    "identifier": "alice",
    "password": "Str0ng@Pass!"
  }'
```

Copy the `accessToken` from the response and use it in subsequent requests:
```bash
curl http://localhost:8080/api/v1/messages/conversation/<other-user-id> \
  -H "Authorization: Bearer <your-access-token>"
```

---

## Running with Docker Compose

Create a `docker-compose.yml` in the project root:

```yaml
version: '3.8'

services:
  mysql:
    image: mysql:8.0
    environment:
      MYSQL_DATABASE:      rippledb
      MYSQL_USER:          rippleuser
      MYSQL_PASSWORD:      ripplepassword
      MYSQL_ROOT_PASSWORD: rootpassword
    ports:
      - "3306:3306"
    volumes:
      - mysql_data:/var/lib/mysql
    command: --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-u", "rippleuser", "-pripplepassword"]
      interval: 10s
      timeout: 5s
      retries: 5

  redis:
    image: redis:7-alpine
    ports:
      - "6379:6379"
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 10s
      timeout: 3s
      retries: 5

  app:
    build: .
    ports:
      - "8080:8080"
    environment:
      DB_USERNAME:   rippleuser
      DB_PASSWORD:   ripplepassword
      REDIS_HOST:    redis
      REDIS_PORT:    "6379"
      JWT_SECRET:    "replace-with-a-secure-32-byte-hex-secret"
    depends_on:
      mysql:
        condition: service_healthy
      redis:
        condition: service_healthy
    restart: on-failure

volumes:
  mysql_data:
```

Add a `Dockerfile` to the project root:

```dockerfile
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY target/ripple-talk-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Build and start everything:
```bash
mvn clean package -DskipTests
docker-compose up --build
```

---

## Running Tests

### Unit tests only (fast, no external dependencies)
```bash
mvn test -Dtest="com.rippletalk.unit.**"
```

### Integration tests (requires Docker for Testcontainers + Redis on localhost:6379)
```bash
mvn test -Dtest="com.rippletalk.integration.**"
```

### Full test suite
```bash
mvn verify
```

### Single test class
```bash
mvn test -Dtest="AuthWorkflowTest"
mvn test -Dtest="MessageServiceTest"
```

> Integration tests use [Testcontainers](https://testcontainers.com/) to spin up a real MySQL 8.0 container automatically. Docker must be running. Redis is expected on `localhost:6379` — start it using step 3 above or via Docker before running integration tests.

---

## Environment Variables

| Variable | Default | Description |
|---|---|---|
| `DB_USERNAME` | `rippleuser` | MySQL username |
| `DB_PASSWORD` | `ripplepassword` | MySQL password |
| `REDIS_HOST` | `localhost` | Redis hostname |
| `REDIS_PORT` | `6379` | Redis port |
| `REDIS_PASSWORD` | *(empty)* | Redis password (if auth enabled) |
| `JWT_SECRET` | dev key (insecure) | 32-byte hex secret for HS256 signing |
| `SERVER_PORT` | `8080` | HTTP server port |

Generate a secure JWT secret:
```bash
openssl rand -hex 32
```

---

## API Versioning

Ripple Talk uses **URL-based versioning**. The current version is `v1` and all endpoints are prefixed with `/api/v1/`.

| Version | Status | Base path |
|---|---|---|
| v1 | ✅ Current | `/api/v1/` |

**Adding a new version (v2):**
1. Add `V2 = API_BASE + "/v2"` to `ApiVersionConstants`.
2. Create new controller classes in a `v2` sub-package with `@RequestMapping(V2_RESOURCE)`.
3. Keep all v1 controllers unchanged during the transition period.
4. Add a new `GroupedOpenApi` bean in `OpenApiConfig` scoped to `/api/v2/**`.

---

## WebSocket Client Example

```javascript
const socket = new SockJS('http://localhost:8080/ws-chat');
const stompClient = Stomp.over(socket);

stompClient.connect(
  { Authorization: `Bearer ${accessToken}` },
  () => {
    // Receive private messages
    stompClient.subscribe('/user/queue/messages', msg => {
      const message = JSON.parse(msg.body);
      console.log('New message:', message.content);
    });

    // Receive group messages
    stompClient.subscribe(`/topic/group/${groupId}`, msg => {
      const message = JSON.parse(msg.body);
      console.log('Group message:', message.content);
    });

    // Watch another user's presence
    stompClient.subscribe(`/topic/presence/${targetUserId}`, msg => {
      const event = JSON.parse(msg.body);
      console.log(`${event.userId} is now ${event.status}`);
    });

    // Send a private message
    stompClient.send('/app/chat.private', {}, JSON.stringify({
      recipientId: 'target-user-uuid',
      content:     'Hello!',
      messageType: 'TEXT'
    }));

    // Send a typing indicator
    stompClient.send('/app/chat.typing.private', {}, JSON.stringify({
      targetId: 'target-user-uuid',
      typing:   true
    }));

    // Mark a message as read
    stompClient.send('/app/chat.read', {}, JSON.stringify({
      messageId: 'message-uuid'
    }));
  }
);
```

---

## Contributing

1. Fork the repository and create a feature branch from `main`.
2. Write tests for any new behaviour — unit tests for service logic, integration tests for endpoints.
3. Ensure `mvn verify` passes with no failures before opening a pull request.
4. Keep commits focused and write clear commit messages.

For bugs or feature requests, open an issue on GitHub with a clear description and reproduction steps.
