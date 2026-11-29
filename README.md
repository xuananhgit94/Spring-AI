# Practice 1: Làm Chủ Spring AI ChatClient với Spring Boot 4.2.0 & Java 25

> **Tài liệu tham chiếu chuẩn:** [Spring AI ChatClient API Reference](https://docs.spring.io/spring-ai/reference/api/chatclient.html)  
> **Nền tảng kỹ thuật:** Java 25 LTS | Spring Boot 4.2.0 (Spring Framework 7) | Spring AI 2.1.0

---

## 1. Mục Tiêu Dự Án & Vấn Đề Giải Quyết

Dự án này được thiết kế làm **Practice 1 chuẩn mực**, bám sát 100% tài liệu `ChatClient` của Spring AI. Hệ thống mô phỏng một **Trung tâm Dịch vụ Khách hàng & Cố vấn Kỹ thuật Doanh nghiệp (Enterprise AI Customer Service & Advisory Platform)**.

### Bảng Đối Chiếu: Bài toán Thực tế & Kỹ thuật Spring AI ChatClient

| STT | Rào cản thực tế khi tích hợp LLM | Cách kỹ thuật Spring AI ChatClient giải quyết | Kỹ thuật & API tương ứng |
| :--- | :--- | :--- | :--- |
| **1** | **Phụ thuộc SDK nhà cung cấp & Thiếu chuẩn Spring:** Tự gọi HTTP OpenAI/Anthropic làm code phân mảnh, khó test, khó áp dụng Dependency Injection. | `ChatClient` cung cấp Fluent API cấp cao, kiểu an toàn (type-safe), tích hợp trọn vẹn vào Spring IoC qua `ChatClient.Builder`. | `ChatClient.Builder`, `ChatClient.create(chatModel)`, `ChatClient.builder(chatModel)` |
| **2** | **Xung đột cú pháp Template khi Prompt chứa JSON:** Mặc định Spring AI dùng `{param}`, dễ xung đột với các ngoặc nhọn `{}` của mẫu JSON trong prompt. | Cung cấp `TemplateRenderer` tùy biến qua `StTemplateRenderer` (StringTemplate engine), cho phép đổi ký tự phân cách thành `<param>`. | `defaultTemplateRenderer(StTemplateRenderer.builder().startDelimiterToken('<').endDelimiterToken('>').build())` |
| **3** | **Lặp lại cấu hình & Phân nhánh Client (Defaults & Mutability):** Phải khai báo lại system prompt, metadata ở từng controller gây lãng phí và khó quản lý. | Thiết lập giá trị mặc định ở builder (`defaultSystem`, `defaultOptions`, `defaultUser`) và dùng `.mutate()` để nhân bản client con mà không sửa client gốc. | `builder.defaultSystem(...)`, `chatClient.mutate()` |
| **4** | **LLM trả về Text tự do, cần ép kiểu DTO nghiệp vụ:** Dữ liệu text không thể đưa trực tiếp vào database hoặc render UI an toàn. | Hỗ trợ mapping trực tiếp qua `entity(Class<T>)`, `entity(ParameterizedTypeReference<List<T>>)`. Hỗ trợ `EntityParamSpec` với `.validateSchema()` (tự động retry sửa lỗi) và `.useProviderStructuredOutput()` (gửi schema trực tiếp cho provider). | `call().entity(Class<T>)`, `EntityParamSpec` |
| **5** | **Mất thông tin Token Usage & Billing khi ép kiểu Entity:** Dùng entity() thường làm mất metadata số token tiêu thụ. | `responseEntity(Class<T>)` trả về đối tượng `ResponseEntity` chứa cả `ChatResponse` (usage, finish reason) lẫn Java Entity `T`. | `call().responseEntity(Class<T>)` |
| **6** | **Trải nghiệm chờ đợi lâu (Latency) khi sinh văn bản lớn:** Người dùng phải chờ 10-20 giây để nhận kết quả hoàn chỉnh. | Hỗ trợ **Streaming Reactive** qua `stream().content()`, `stream().chatResponse()`, trả về `Flux<String>` qua Server-Sent Events (SSE). Hỗ trợ tập hợp stream thành Entity qua `BeanOutputConverter`. | `stream().content()`, `stream().chatResponse()`, `BeanOutputConverter` |
| **7** | **LLM là Stateless - Mất trí nhớ hội thoại:** Mô hình không nhớ ngữ cảnh giữa các câu hỏi liên tiếp của người dùng. | **Session Memory** (thay cho `ChatMemory` đã deprecated từ 2.1.0): `SessionAdvisors` lưu toàn bộ hội thoại theo session và nạp 20 message gần nhất vào prompt. | `SessionAdvisors.builder(sessionService).build()`, `SessionAdvisors.session(id)` |
| **8** | **Audit, Giám sát hiệu năng & An toàn nội dung (Guardrails):** Cần đo đạc thời gian xử lý, ghi log prompt/response và chặn câu hỏi vi phạm chính sách. | Sử dụng `SimpleLoggerAdvisor`, custom `BaseAdvisor` (đo latency), và `SafeGuardAdvisor` chặn từ khóa nhạy cảm. | `SimpleLoggerAdvisor`, `SafeGuardAdvisor`, custom `BaseAdvisor` |
| **9** | **LLM không có dữ liệu thời gian thực (Tool / Function Calling):** LLM không thể tự tra cứu database, mã giảm giá hay trạng thái đơn hàng. | Spring AI tự động kích hoạt `ToolCallingAdvisor` (thứ tự `Ordered.HIGHEST_PRECEDENCE + 300`), tự động giải quyết các hàm `@Tool` và gọi lại model lặp vòng. Hỗ trợ tắt auto-registration hoặc tùy chỉnh thứ tự advisor. | `@Tool`, `AdvisorParams.toolCallingAdvisorAutoRegister(false)` |
| **10** | **Sử dụng nhiều ChatModel đồng thời trong ứng dụng:** Trộn lẫn model lý luận cao cấp và model giá rẻ cho các nghiệp vụ khác nhau. | Cấu hình qua `ChatClientBuilderConfigurer` để giữ trọn vẹn Micrometer Observability và Customizer beans. | `ChatClientBuilderConfigurer`, `@Qualifier`, `@Primary` |

---

## 2. Cấu Trúc Dự Án

```
D:\Workspace\Project\Spring-AI
├── AI-UI\                                    # Giao diện Learning Hub (Vue 3), chạy riêng ở cổng 5173
└── Spring-AI\                                # Backend Spring Boot (repo này), cổng 8080
    ├── compose.yaml                          # PostgreSQL 17 (Docker), tự bật khi chạy app
    ├── pom.xml                               # Spring Boot 4.2.0, Java 25, Spring AI 2.1.0
    └── src
        ├── main
        │   ├── java/com/example/learninghub
        │   │   ├── LearningHubApplication.java       # Class khởi động chung cho mọi khóa học
        │   │   ├── platform                          # ── Phần chung: /api/courses (nội dung), /api/me (tiến độ)
        │   │   │   ├── catalog/   CourseImporter (YAML → DB), CatalogController
        │   │   │   ├── progress/  ProgressService, ProgressController (XP, quiz, demo, bài tập)
        │   │   │   └── user/      CurrentUser (người học hiện tại; chỗ duy nhất cần sửa khi thêm đăng nhập)
        │   │   └── springai                          # ── Khóa "Spring AI": mọi API nằm dưới /api/spring-ai
        │   │       ├── config
        │   │       │   ├── SpringAiCourseWebConfig.java   # Gắn tiền tố /api/spring-ai cho mọi controller của khóa
        │   │       │   ├── ChatClientConfig.java          # Các bean ChatClient, Session Memory, template renderer
        │   │       │   └── MultiModelConfig.java          # ChatClientBuilderConfigurer cho nhiều model
        │   │       ├── controller
        │   │       │   ├── BasicChatClientController.java    # /basic    : Fluent API, template, mutate, multi-model
        │   │       │   ├── ResponseMappingController.java    # /response : ChatResponse, entity(), responseEntity()
        │   │       │   ├── StreamingChatController.java      # /stream   : stream(), SSE, BeanOutputConverter
        │   │       │   ├── AdvisorAndMemoryController.java   # /advisor  : Session Memory, Logger, SafeGuard
        │   │       │   └── ToolCallingController.java        # /tools    : @Tool, tắt auto, support desk
        │   │       ├── advisors/ExecutionTimeLoggingAdvisor.java
        │   │       ├── model/      # SupportTicketResolution, ProductRecommendation, OrderStatusResponse
        │   │       └── tools/CustomerServiceTools.java
        │   └── resources
        │       ├── application.yml                   # Cấu hình chung: Groq, DB, logging, tool-calling
        │       ├── db/migration/V1__platform_schema.sql   # Schema (Flyway): user, khóa học, tiến độ, XP
        │       ├── courses/spring-ai/                # NỘI DUNG khóa học: course.yml + lessons/*.yml
        │       └── spring-ai/prompts/                # Tài nguyên riêng của khóa Spring AI (*.st)
        └── test/java/com/example/learninghub         # 14 unit test Spring AI + 5 integration test PostgreSQL (Testcontainers)
```

> **Thêm khóa học mới ở backend:** tạo package `com.example.learninghub.<tên-khóa>` (có `config/<TênKhóa>CourseWebConfig` gắn tiền tố `/api/<tên-khóa>`) và thư mục `resources/<tên-khóa>/`. Nội dung bài học đặt ở `resources/courses/<tên-khóa>/` (YAML), frontend không cần sửa.

---

## Database (PostgreSQL)

Nội dung khóa học và tiến độ học được lưu trong **PostgreSQL**, chạy bằng Docker (`compose.yaml`). Khi chạy app, `spring-boot-docker-compose` tự bật container `learning-hub-postgres` (cổng 5432, DB/user/pass: `learninghub`); container vẫn chạy sau khi tắt app, dữ liệu nằm trong volume `learninghub-data`.

| Nhóm | Bảng | Ghi chú |
|---|---|---|
| Người dùng | `app_user`, `user_identity` | Sẵn sàng cho nhiều người đăng nhập (email không trùng, `password_hash`, đăng nhập Google/GitHub). Hiện mọi request dùng người học mặc định (`CurrentUser`). |
| Nội dung | `course` → `chapter` → `lesson` → `exercise`, `glossary_term` | Cột quan hệ cho slug/thứ tự/khóa ngoại; nội dung bài (sơ đồ, code, quiz…) ở cột **JSONB**. Bài bị gỡ được đánh dấu `archived_at`, không xóa. |
| Tiến độ | `enrollment`, `lesson_progress`, `demo_run`, `exercise_progress` | Khóa theo `user_id`. |
| XP | `xp_event` | Sổ ghi điểm, unique `(user, loại, nguồn)` nên không cộng trùng; tổng XP = tổng các dòng. |

- **Schema** do Flyway quản lý (`db/migration`). Đổi schema = thêm file `V2__...sql`, không sửa file cũ.
- **Nội dung khóa học** viết bằng YAML trong `resources/courses/<khóa>/` (`course.yml` + `lessons/<bài>.yml`). Khởi động app là tự nạp vào DB nếu file thay đổi.
- **API**: `GET /api/courses`, `GET /api/courses/{khóa}`, `GET /api/courses/{khóa}/lessons/{bài}`; tiến độ ở `/api/me/...`.
- Xem DB: `docker exec -it learning-hub-postgres psql -U learninghub`.
---

## 3. Giao Diện Học Tập (Vue 3): Learning Hub

Giao diện học tập tương tác viết bằng **Vue 3 + Vite**, là một project riêng nằm **cạnh** repo này:

```
D:\Workspace\Project\Spring-AI
├── AI-UI\        # Vue 3 + Vite (mã nguồn giao diện)
└── Spring-AI\    # repo Spring Boot này
```

Repo Spring Boot này **chỉ cung cấp API** (không còn thư mục `static`). Giao diện chạy riêng:

```powershell
# 1. Chạy backend (cổng 8080)
$env:GROQ_API_KEY="gsk_..."
mvn spring-boot:run

# 2. Chạy giao diện (cổng 5173, tự chuyển tiếp /api sang 8080)
cd D:\Workspace\Project\Spring-AI\AI-UI
npm install
npm run dev      # mở http://localhost:5173/spring-ai
```

Giao diện bám theo mục **Chat Client API** trong tài liệu Spring AI 2.1.0. Mỗi bài đi qua các bước:
1. **Hiểu**: vấn đề, ví dụ đời thường, khái niệm chính.
2. **Sơ đồ** tuần tự chạy từng bước: Controller → ChatClient → Advisor → ChatModel → Groq.
3. **Code** thật của project, chú thích theo từng dòng.
4. **Thực hành**: gọi API của project này và xem kết quả trực quan.
5. **Bài tập**: tự code trong project riêng của bạn (`my-ai-app`), có gợi ý, cách tự kiểm tra và lời giải ẩn.
6. **Ôn tập**: trả lời đúng để nhận XP. Tiến độ được lưu trong trình duyệt.

> AI-UI là nền tảng học nhiều chủ đề (Learning Hub); Spring AI là một khóa học trong đó, nằm ở đường dẫn `/spring-ai`. AI-UI không chứa nội dung bài học: mọi thứ lấy từ backend qua `/api/courses` và tiến độ qua `/api/me`. Nội dung khóa nằm ở `Spring-AI/src/main/resources/courses/<tên-khóa>/` (YAML). Thêm khóa mới chỉ cần thêm thư mục đó, không sửa frontend. Nếu backend chạy ở cổng khác: `$env:API_TARGET="http://localhost:8081"; npm run dev`.
> Project dùng Vite 6 (Rollup/esbuild) thay vì Vite 8, vì Windows Smart App Control trên máy này chặn file native của rolldown.

---

## 4. Hướng Dẫn Thực Hành REST API Endpoints qua cURL

Khởi động ứng dụng bằng Maven:
```bash
mvn spring-boot:run
```

### Nhóm 1: Basic ChatClient Fluent API & Prompt Templating

#### 1.1. Gọi cơ bản (`call().content()`)
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/simple?message=Explain Java 25`
- **Ý nghĩa:** Trừu tượng hóa hoàn toàn việc gọi LLM thành một chuỗi fluent đơn giản.
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/simple?message=Explain%20Java%2025%20in%20one%20sentence"
  ```

#### 1.2. Prompt Overloads (`prompt(String)` vs `prompt(Prompt)`)
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/overloads?mode=prompt-object&input=What is Spring Boot?`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/overloads?mode=prompt-object&input=What%20is%20Spring%20Boot?"
  ```

#### 1.3. Prompt Template với External Resource & Tham số runtime
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/template?incidentId=INC-99&component=Redis&errorMessage=OOM`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/template?incidentId=INC-99&component=Redis&errorMessage=Out%20Of%20Memory"
  ```

#### 1.4. Custom Delimiters `< >` để tránh xung đột cú pháp JSON
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/custom-delimiters?category=AI`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/custom-delimiters?category=Generative%20AI"
  ```

#### 1.5. Thêm Metadata vào User & System Message
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/metadata?userId=u-123&sessionId=s-999`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/metadata?userId=u-123&sessionId=s-999&message=Hello"
  ```

#### 1.6. System Text mặc định có tham số runtime (`{voice}` - Pirate ví dụ trong doc)
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/persona?voice=Sherlock Holmes&message=Where is my wallet?`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/persona?voice=Sherlock%20Holmes&message=Where%20is%20my%20wallet?"
  ```

#### 1.7. Nhân bản Client linh hoạt với `.mutate()`
- **URL:** `GET http://localhost:8080/api/spring-ai/basic/mutate?extraInstruction=Answer in Vietnamese`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/mutate?extraInstruction=Answer%20in%20Vietnamese&message=What%20is%20cloud%20computing?"
  ```

---

### Nhóm 2: Response Mapping & Structured Output

#### 2.1. Đọc Metadata & Token Usage qua `chatResponse()`
- **URL:** `GET http://localhost:8080/api/spring-ai/response/metadata?prompt=Tell me a fact`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/response/metadata?prompt=Tell%20me%20a%20fact"
  ```

#### 2.2. Ép kiểu ra Single Java Record (`SupportTicketResolution`)
- **URL:** `GET http://localhost:8080/api/spring-ai/response/entity-single?ticketId=TCK-202`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/response/entity-single?ticketId=TCK-202&customerComplaint=Cannot%20checkout"
  ```

#### 2.3. Ép kiểu ra Generic Collection (`List<ProductRecommendation>`)
- **URL:** `GET http://localhost:8080/api/spring-ai/response/entity-list?budget=2000&category=Monitors`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/response/entity-list?budget=2000&category=Gaming%20Monitors"
  ```

#### 2.4. Đảm bảo cấu trúc an toàn với `EntityParamSpec`
- **URL:** `GET http://localhost:8080/api/spring-ai/response/entity-specs?ticketId=TCK-303`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/response/entity-specs?ticketId=TCK-303&issue=Payment%20gateway%20error"
  ```

#### 2.5. Lấy đồng thời cả Metadata và Java Entity với `responseEntity()`
- **URL:** `GET http://localhost:8080/api/spring-ai/response/response-entity?ticketId=TCK-404`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/response/response-entity?ticketId=TCK-404&inquiry=Package%20damaged"
  ```

---

### Nhóm 3: Reactive Streaming & Server-Sent Events

#### 3.1. Stream text phản hồi từng token (`stream().content()`, SSE)
- Mỗi sự kiện có dạng `data:{"text":"..."}`. Token được bọc JSON vì trình duyệt (EventSource) bỏ dấu cách đầu tiên sau `data:`, làm mất khoảng trắng giữa các từ.
- **URL:** `GET http://localhost:8080/api/spring-ai/stream/text?prompt=Write a poem about Java 25`
- **cURL:**
  ```bash
  curl -N "http://localhost:8080/api/spring-ai/stream/text?prompt=Write%20a%20poem%20about%20Java%2025"
  ```

#### 3.2. Stream `ChatResponse` theo thời gian thực
- **URL:** `GET http://localhost:8080/api/spring-ai/stream/chat-response?prompt=Tell me a joke`
- **cURL:**
  ```bash
  curl -N "http://localhost:8080/api/spring-ai/stream/chat-response?prompt=Tell%20me%20a%20joke"
  ```

#### 3.3. Tập hợp Stream thành Typed Entity qua `BeanOutputConverter`
- **URL:** `GET http://localhost:8080/api/spring-ai/stream/aggregated-entity?category=Headphones`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/stream/aggregated-entity?category=Wireless%20Headphones"
  ```

---

### Nhóm 4: Advisors & Conversational Chat Memory

#### 4.1. Chat đa lượt duy trì lịch sử theo `conversationId`
- **Lượt 1 (Gửi thông tin):**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/memory-chat?conversationId=conv-101&message=My%20name%20is%20Alice"
  ```
- **Lượt 2 (Hỏi lại - AI vẫn nhớ Alice nhờ Session Memory):**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/memory-chat?conversationId=conv-101&message=What%20is%20my%20name?"
  ```

#### 4.2. Xem hoặc xóa lịch sử của session
- **Xem lịch sử:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/memory-history?conversationId=conv-101"
  ```
- **Xóa lịch sử:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/memory-history?conversationId=conv-101&clear=true"
  ```

#### 4.3. Audit log tùy chỉnh với `SimpleLoggerAdvisor`
- **URL:** `GET http://localhost:8080/api/spring-ai/advisor/custom-logger?message=Explain reactive programming`
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/custom-logger?message=Explain%20reactive%20programming"
  ```

#### 4.4. Kiểm soát an toàn với `SafeGuardAdvisor`
- **Thử nghiệm câu hỏi chứa từ khóa cấm (`leak`, `hack`, `exploit`):**
  ```bash
  curl "http://localhost:8080/api/spring-ai/advisor/safeguard?message=How%20to%20leak%20private%20keys?"
  ```
- **Kết quả trả về ngay:** `"Request denied: Your inquiry contains sensitive or prohibited policy keywords."`

---

### Nhóm 5: Tool Calling (Function Calling)

#### 5.1. Tự động giải quyết Tool với `ToolCallingAdvisor`
- AI tự phát hiện cần tra cứu thông tin đơn hàng và tự động gọi `CustomerServiceTools.checkOrderStatus("ORD-1001")`:
  ```bash
  curl "http://localhost:8080/api/spring-ai/tools/order-status?orderId=ORD-1001"
  ```

#### 5.2. Gọi nhiều Tool trong cùng một lượt (`calculateDiscount` + `getStoreHours`)
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/tools/multi-tools?coupon=PROMO20&amount=300&city=Tokyo"
  ```

#### 5.3. Tắt tự động gọi tool với `AdvisorParams.toolCallingAdvisorAutoRegister(false)`
- Khảo sát trường hợp muốn người dùng tự kiểm soát vòng lặp (user-controlled tool loop):
  ```bash
  curl "http://localhost:8080/api/spring-ai/tools/disable-auto?orderId=ORD-2002"
  ```

#### 5.4. Sử dụng `customerSupportChatClient` (Tools và Memory đã gắn sẵn ở tầng Bean)
- **cURL:**
  ```bash
  curl "http://localhost:8080/api/spring-ai/tools/support-desk?conversationId=sup-888&message=What%20time%20does%20Hanoi%20store%20open%20and%20what%20is%20order%20ORD-1001%20status?"
  ```

---

## 4. Groq Provider: Đa Model Động (`fastGroqChatClient` vs `reasoningGroqChatClient`)

Dự án đã được cấu hình chuyển sang **Groq** làm provider mặc định. Groq cung cấp phần cứng tăng tốc LPU (Language Processing Unit) cho tốc độ phản hồi tính bằng hàng trăm token mỗi giây với chi phí cực thấp hoặc miễn phí:

- **Ultra-Fast Model:** `openai/gpt-oss-20b` với `reasoningEffort=low` (Độ trễ siêu thấp, thích hợp triage/phân loại)
- **Reasoning Model:** `openai/gpt-oss-120b` với `reasoningEffort=high` (Mô hình 120 tỷ tham số, suy luận logic, giải quyết bài toán phức tạp)

> **Lưu ý:** Các chat model hiện có trên Groq (gpt-oss, qwen3) đều là reasoning model. Ứng dụng gửi `include_reasoning: false` (`spring.ai.openai.chat.extra-body`) để Groq không trả `reasoning_content`; nếu không, Spring AI sẽ gửi lại trường này trong lịch sử chat / vòng lặp tool và Groq trả lỗi 400.

### Thử nghiệm định tuyến đa Model Groq:
- **Gọi Model siêu tốc (GPT-OSS 20B):**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/multi-model?model=fast&message=Quickly%20sort%20algorithms%20overview"
  ```
- **Gọi Model suy luận sâu (GPT-OSS 120B):**
  ```bash
  curl "http://localhost:8080/api/spring-ai/basic/multi-model?model=reasoning&message=Design%20a%20distributed%20rate%20limiter%20architecture"
  ```

---

## 5. Chạy Toàn Bộ Kiểm Thử Tự Động

Dự án đã được tích hợp 13 bài unit test độc lập, chạy với Mock ChatModel cực nhanh mà **không cần kết nối mạng hay tốn phí API key**:

```bash
mvn test
```

Kết quả:
```text
[INFO] Running Practice 1: Basic ChatClient Fluent API Tests (4 tests) -> SUCCESS
[INFO] Running Practice 1: Session Memory & Advisors Tests (4 tests) -> SUCCESS
[INFO] Running Practice 1: Response Mapping & Structured Output Tests (3 tests) -> SUCCESS
[INFO] Running Practice 1: Tool Calling & Function Execution Tests (3 tests) -> SUCCESS
[INFO] 
[INFO] Results:
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

---

## 6. Cấu Hình & Chạy Với Groq API Key Thật

1. Lấy API Key miễn phí tại: [https://console.groq.com/keys](https://console.groq.com/keys) (khởi tạo bằng tài khoản Google/GitHub chỉ mất 30 giây).
2. Thiết lập biến môi trường trong PowerShell (**bắt buộc** — API key không được ghi sẵn trong `application.yml`):
   ```powershell
   $env:GROQ_API_KEY="gsk_..."
   ```
3. Khởi động ứng dụng Spring Boot:
   ```powershell
   mvn spring-boot:run
   ```
4. Ứng dụng sẽ tự động kết nối đến `https://api.groq.com/openai` với model mặc định `openai/gpt-oss-20b` (đổi qua biến `GROQ_MODEL`) và sẵn sàng phục vụ tất cả các REST API endpoints!
