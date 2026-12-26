# Halo AI 編輯助手

給 Halo 2.28+ 文章與單頁編輯器使用的 AI 側邊欄外掛。使用者可以在側邊欄用自然語言和 AI 對話，讓 AI 修改整篇文章、從零起草一篇文章，或先在文章中選取一段文字，再只針對選取範圍與 AI 協作。

外掛直接擴充 Halo 預設富文本編輯器，不需要替換編輯器。AI 能力依照 Halo 官方規範接入 **AI Foundation**：本外掛不自行要求或儲存供應商 API Key，而是透過 AI Foundation 的 `AiModelService` 使用管理員已設定的語言模型。

## 功能特色

- **整合 Halo 預設編輯器**：透過官方 `default:editor:extension:create` 擴充點加入工具列按鈕與選取文字的浮動選單，不替換原有編輯器。
- **選取段落或整篇文章**：在文章中選取文字後，浮動選單會出現「問 AI 關於這段內容」；側邊欄也可隨時切換「選取段落 / 整篇文章」。
- **接入 Halo AI Foundation**：透過 `ExtensionGetter` 取得 `AiModelService`，再呼叫 `LanguageModel.generateText()`；供應商、API Key、模型能力與參數映射都由 AI Foundation 管理。
- **模型選擇器**：外掛設定使用 AI Foundation 註冊的 `$formkit: aiModelSelector`，可選擇特定語言模型，或留空使用 AI Foundation 的預設語言模型。
- **結構化輸出**：以 AI Foundation 的 `OutputSpec` / `JsonSchema` 約束 `reply`、`action`、`replacementHtml`、`summary` 欄位，降低模型回傳格式錯誤的機率。
- **自然語言對話**：側邊欄會帶入文章標題、目前範圍、文章上下文與最近對話，支援追問與多輪調整。
- **快速編輯指令**：潤飾文句、精簡內容、擴充內容、修正錯字、調整語氣、加入 CTA。
- **先預覽再套用**：AI 回傳修改前後預覽與變更摘要，按「套用變更」才寫入編輯器，並可一鍵「復原」。
- **從零起草**：文章空白時可直接輸入主題或指示，AI 會撰寫完整文章主體 HTML，不再要求先有內容。
- **即時寫入**：全文起草與全文修改透過 AI Foundation 串流輸出，邊生成邊寫入編輯器，最後仍可一鍵復原。
- **可選自動套用**：側邊欄右下角可開啟「自動套用」，AI 回覆修改後直接寫入文章（仍可復原）；預設關閉。
- **只討論、不亂改**：當使用者只是提問、分析或聊天，AI 會回傳 `action: none`，不會修改文章。
- **安全防護**：限制全文與選取字元數、強制作用範圍、清理 AI 產生的 HTML、阻擋事件屬性與危險標籤，並由 Tiptap schema 再次驗證。
- **完整介面**：支援深色模式、行動版版面、Enter 傳送、Shift+Enter 換行、停止產生、錯誤提示與設定引導。
- **AI 封面圖生成**：側邊欄可依標題、內文與畫面描述生成封面，先預覽再存入 Halo 媒體庫並套用至目前文章封面。
- **風格提示詞強化**：所選風格會放在圖片提示詞最前面，並以負向提示詞抑制通用藍色霓虹科技插畫；側邊欄可展開查看本次送出的風格與提示詞。
- **可見的 AI 思考摘要**：顯示 AI Foundation 模型回傳的 reasoning 摘要與即時階段；若模型不提供 reasoning，則顯示理解指示、分析文章、規劃修改與檢查格式的執行摘要。

## 系統需求

| 項目 | 需求 |
| --- | --- |
| Halo | 2.28.0 以上 |
| AI Foundation | 1.0.0 以上、低於 2.0.0 |
| 語言模型 | 文章編輯功能需要；可與圖片模型不同 |
| 圖片生成模型 | 封面圖功能需要；必須支援 text-to-image |
| 建置 JDK | Java 21 |
| 建置 Node.js | Node.js 20 以上（實測 Node.js 24） |
| 套件管理 | pnpm 9 以上（實測 pnpm 11） |

外掛的 `plugin.yaml` 已宣告必選依賴：

```yaml
spec:
  pluginDependencies:
    ai-foundation: ">=1.0.0 & <2.0.0"
```

Halo 會在啟用本外掛前確認 AI Foundation 可用。若尚未安裝 AI Foundation，請先到 Halo 應用市場安裝並啟用官方 **AI Foundation**（App ID：`app-acslk9nu`）。

## 安裝與設定

### 1. 先設定 AI Foundation

1. 在 Halo 控制台前往「外掛」，安裝並啟用 **AI Foundation**。
2. 進入 AI Foundation 的設定頁。
3. 新增至少一個 AI 供應商（例如 OpenAI、DeepSeek、OpenRouter、Ollama 等）並設定 API Key。
4. 新增或啟用一個語言模型，必要時設定 AI Foundation 的預設語言模型。若要使用封面圖生成，另新增一個支援 text-to-image 的圖片生成模型。
5. 可在 AI Foundation 的模型測試工作台確認模型可以正常回應。

### 2. 建置並安裝本外掛

Windows：

```powershell
.\gradlew.bat build
```

macOS / Linux：

```bash
./gradlew build
```

建置完成後，外掛 JAR 位於：

```text
build/libs/halo-ai-editor-1.3.2.jar
```

在 Halo 控制台前往「外掛」→「安裝」，上傳 `halo-ai-editor-1.3.2.jar`，安裝完成後啟用「Halo AI 編輯助手」。

### 3. 設定本外掛

前往 Halo 控制台 →「外掛」→「Halo AI 編輯助手」→「設定」。

#### AI Foundation 模型

| 欄位 | 說明 | 預設值 |
| --- | --- | --- |
| 啟用 AI 編輯助手 | 關閉後，工具列與側邊欄不會呼叫 AI Foundation | 開啟 |
| 語言模型 | 使用 `aiModelSelector` 從 AI Foundation 的語言模型中選擇；留空時使用 AI Foundation 的預設語言模型 | 留空 |
| 溫度 | 0 到 2；修改文章建議 0.2 到 0.7；實際參數由 AI Foundation 依模型設定映射 | `0.4` |
| 最大回覆 Token | 單次回覆上限 | `4096` |
| 請求逾時（秒） | 等待模型回應的時間 | `90` |

> 「語言模型」欄位儲存的是 AI Foundation 的 `AiModel.metadata.name`，不是供應商名稱或供應商原始模型 ID。供應商 API Key、模型能力、統一參數映射與重試策略都由 AI Foundation 管理。

#### 編輯行為

| 欄位 | 說明 | 預設值 |
| --- | --- | --- |
| 自訂系統提示詞 | 取代內建的編輯人設；結構化輸出欄位語意與安全限制仍會自動附加 | 空 |
| 全文最大字元數 | 全文編輯時可送入 AI 的最大文章 HTML 長度上限 | `30000` |
| 選取段落最大字元數 | 選取段落時可送入 AI 的文字長度上限 | `8000` |
| 允許 AI 修改整篇文章 | 關閉後，AI 只能修改使用者明確選取的段落 | 開啟 |

#### 封面圖生成

| 欄位 | 說明 | 預設值 |
| --- | --- | --- |
| 啟用封面圖生成 | 控制側邊欄是否顯示可用的封面圖生成流程 | 開啟 |
| 圖片生成模型 | 使用 `aiModelSelector` 選擇 AI Foundation 的 `image-generation` 模型；留空時使用預設圖片模型 | 留空 |
| 預設風格 | 自動判斷、編輯雜誌、極簡留白、精緻插畫、寫實攝影、現代科技 | `auto` |
| 預設圖片比例 | 16:9、4:3、1:1、3:4、21:9 | `16:9` |
| 封面生成逾時（秒） | 圖片生成通常較慢，預設給予較長等待時間 | `150` |

## 使用方式

### 開啟側邊欄

文章或單頁編輯器中有兩個入口：

- 編輯器上方工具列最右側的「AI 編輯助手」星芒按鈕。
- 頁面右下角的「AI 編輯助手」懸浮按鈕。

### 從零起草文章

1. 保持文章內容空白，側邊欄選擇「整篇文章」。
2. 直接輸入想寫的主題、角度與語氣，例如「請寫一篇介紹時間管理方法的完整文章，包含實用步驟與常見錯誤」。
3. AI 會從頭撰寫完整文章，內容會即時出現在編輯器中；標題區塊旁的藍色標記表示目前正在產生的位置。
4. 生成期間可按「停止」取消，原本內容會被還原。
5. 完成後可按訊息上的「復原」還原，或確認內容後儲存文章。

### 即時寫入全文修改

1. 在側邊欄選擇「整篇文章」。
2. 確認右下角「即時寫入」已開啟（預設開啟）。
3. 輸入修改指示，例如「請把全文改得更精簡」。
4. AI 會透過串流逐步改寫編輯器內容，可即時看到文字變動；完成後仍可用「復原」還原。
5. 若只是提問或分析，系統仍使用原本的對話流程，不會直接覆寫文章。
### 修改整篇文章

1. 在側邊欄上方選擇「整篇文章」。
2. 輸入指示，例如「請把全文改得更精簡，並保留所有事實與小標題」。
3. 或直接點選「潤飾文句」、「精簡內容」等快速指令。
4. 查看 AI 回覆與修改前後預覽。
5. 點「套用變更」寫入編輯器；需要還原時點「復原」。

### 生成文章封面

1. 在側邊欄上方切換到「生成封面」。
2. 可輸入想要的畫面，例如「清晨桌面、手沖咖啡、自然光、留白構圖」；留空時 AI 會依文章標題與內容自行構思。
3. 選擇視覺風格與圖片比例，文章封面建議使用 `16:9`。
4. 點「生成封面圖」，完成後先檢查下方「這次的封面」預覽；可展開「查看本次送出的風格與提示詞」確認實際送出的內容。
5. 點「套用為文章封面」。圖片會先存入 Halo 媒體庫，再更新目前文章的封面欄位。
6. 回到文章頁右上角按「儲存」。若文章尚未建立，請先儲存文章，封面變更才會一併寫入。

### 編輯已送出的訊息

- 已送出的使用者訊息右側有「編輯」按鈕，可修正錯字後重新送出。
- 送出編輯後會移除原訊息與其後回覆，再用修正後的內容重新產生回覆。
- 編輯期間會顯示提示，可按「取消」放棄修改。
### 查看 AI 思考摘要

- 每次 AI 回覆上方會顯示可展開的「AI 思考過程（摘要）」。
- 即時寫入時，會先顯示目前階段（理解指示、模型思考、產生內容），並即時更新模型回傳的 reasoning 摘要。
- 思考摘要由模型與供應商決定；若模型只回傳最終答案，外掛會顯示執行步驟摘要，不會捏造模型的完整內部推理。

### 只修改選取段落

1. 在文章編輯器中選取一段文字。
2. 浮動工具列會出現星芒按鈕「問 AI 關於這段內容」，點擊它。
3. 側邊欄會自動切換到「選取段落」，顯示已選取字數與內容預覽。
4. 輸入指示，例如「把這段改寫成更適合部落格閱讀的語氣」。
5. 套用後只會替換原本選取的範圍，不會改動文章其他部分。

> 在側邊欄開著的時候，只要在文章中重新選取文字，側邊欄的選取範圍就會自動更新。

### 只想討論，不想改文章

直接輸入問題，例如：

- 「這段論點有什麼問題？」
- 「幫我想三個更好的小標題，先不要修改文章。」
- 「這篇文章的結構哪裡可以更清楚？」

AI 會回覆分析與建議，`action` 為 `none`，不會產生修改卡片，也不會改動文章。

### 自動套用

側邊欄輸入框右下角有「自動套用」開關，預設關閉。

- 關閉時：AI 產生修改卡片，由使用者按「套用變更」。
- 開啟時：AI 回覆修改後直接套用至編輯器，仍可透過卡片上的「復原」還原。

偏好會儲存在瀏覽器 `localStorage` 的 `halo:ai-editor:auto-apply`。

## AI Foundation 整合方式

```text
Halo 預設編輯器
  │  選取範圍 / 全文 / 對話
  ▼
Console UI 側邊欄（瀏覽器）
  │  POST /apis/console.api.halo-ai-editor.halo.run/v1alpha1/assistant/-/chat
  ▼
Halo AI 編輯助手 Java 後端
  │  驗證範圍與長度、組裝提示詞
  │  ExtensionGetter.getEnabledExtension(AiModelService.class)
  ▼
AI Foundation：AiModelService.languageModel(modelName)
  │  解析 AiModel、Provider、API Key 與模型能力
  ▼
AI Foundation LanguageModel.generateText(GenerateTextRequest)
  │  .output(OutputSpec.object(JsonSchema...)) 結構化輸出
  ▼
GenerateTextResult.text / output
  │  解析、清理 HTML、檢查 action 與範圍
  ▼
側邊欄顯示修改前後預覽 → 使用者套用或自動套用 → Tiptap schema 寫入編輯器
```

實作重點：

- **跨外掛服務取得方式**：Halo 外掛的 Spring ApplicationContext 彼此隔離，因此不直接 `@Autowired AiModelService`，而是注入 `ExtensionGetter`，呼叫 `getEnabledExtension(AiModelService.class)`。
- **模型名稱**：`modelName` 使用 `AiModel.metadata.name`；`null` 或空白代表使用 AI Foundation 的預設語言模型。
- **結構化輸出**：`AiResponseSchema` 依 `selection` / `document` 範圍建立不同的 action enum，透過 `GenerateTextRequest.output(...)` 交給 AI Foundation 解析與驗證。
- **Provider-neutral 請求**：只設定 `system`、`prompt`、`temperature`、`maxOutputTokens`、`maxRetries`、`timeouts` 等統一欄位，不直接接觸供應商 API 或 API Key。
- **狀態檢查**：側邊欄開啟時會呼叫本外掛的狀態 API，後端透過 `ExtensionGetter` 嘗試解析所選模型，回傳是否可用、模型標籤與不可用原因。

## 安全與資料流

安全設計：

- **不儲存供應商 API Key**：API Key 只存在 AI Foundation 的供應商設定中，本外掛沒有 API Key 設定欄位，也不會回傳任何密鑰。
- **作用範圍強制**：`selection` 範圍只能產生 `replace_selection`；`document` 範圍只能產生 `replace_document`，範圍不符會被降級為 `none`。
- **HTML 清理**：移除 `script`、`style`、`iframe`、事件屬性、`javascript:` URL 等危險內容；最後仍由 Tiptap schema 驗證可插入的節點與標記。
- **避免覆蓋新內容**：
  - 套用段落修改前，會確認選取範圍文字仍與送出時相同。
  - 套用全文修改前，會確認文章在等待 AI 回覆期間沒有被修改。
  - 套用後若文章又有其他變更，會阻止使用外掛的「復原」覆蓋新內容，改提示使用編輯器內建復原（Ctrl/⌘+Z）。
- **長度限制**：指示、選取內容與全文 HTML 都有上限，超過時回傳明確錯誤。

> 使用 AI 功能時，文章內容或選取段落會經由 AI Foundation 傳送給管理員設定的 AI 供應商。請只設定你信任的供應商，並避免把不適合外傳的機密內容交給第三方模型。

## 權限

外掛提供角色範本 `role-template-halo-ai-editor-use`，並透過 Halo 的角色聚合機制自動附加到：

- `role-template-manage-posts`（文章管理）
- `role-template-manage-singlepages`（單頁管理）

因此，超級管理員與擁有文章／單頁管理權限的角色可以使用 AI 編輯助手。若你建立自訂角色，請確認該角色包含上述任一管理角色，或由管理員另外授予 `assistant` 的 `get` / `create` 權限。

## Console API

API group：`console.api.halo-ai-editor.halo.run/v1alpha1`

### `GET /assistant/-/status`

回傳目前設定狀態，不包含任何密鑰：

```json
{
  "enabled": true,
  "configured": true,
  "model": "my-openai-model",
  "provider": "AI Foundation",
  "reason": "",
  "allowFullDocumentEdit": true,
  "maxDocumentChars": 30000,
  "maxSelectionChars": 8000
}
```

若設定頁的「語言模型」留空且 AI Foundation 已設定預設語言模型，`model` 會是 `AI Foundation 預設模型`。

### `POST /assistant/-/chat`

請求範例：

```json
{
  "instruction": "請把這段改得更精簡。",
  "scope": "selection",
  "title": "把複雜的事說清楚",
  "documentHtml": "",
  "documentContext": "文章上下文文字…",
  "selectionText": "好的內容不是把話說得更多，而是讓讀者更快看見重點。",
  "selectionHtml": "<p>好的內容不是把話說得更多，而是讓讀者更快看見重點。</p>",
  "selectionKind": "blocks",
  "locale": "zh-TW",
  "history": [
    { "role": "user", "content": "上一輪的指示" },
    { "role": "assistant", "content": "上一輪的回覆" }
  ]
}
```

回傳範例：

```json
{
  "reply": "已替你精簡選取段落，保留原意並讓節奏更俐落。",
  "action": "replace_selection",
  "replacementHtml": "<p>好的內容不在於說得更多，而在於讓讀者更快看見重點。</p>",
  "summary": "精簡句子並強化節奏，保留原意。",
  "model": "my-openai-model",
  "reasoning": "先確認修改範圍與原意，再精簡句子並檢查 HTML。"
}
```

`action` 可能為：

- `replace_selection`：替換目前選取範圍
- `replace_document`：替換整篇文章
- `none`：只回覆對話，不修改文章

## 專案結構

```text
.
├─ build.gradle                         # Java / Halo 外掛建置設定
├─ settings.gradle                      # 根專案與 ui 子專案
├─ src/main/java/run/halo/haloai/
│  ├─ HaloAiEditorPlugin.java           # 外掛生命週期
│  ├─ config/                           # AI Foundation 語言、行為與封面圖設定
│  ├─ dto/                              # API 請求和回應資料結構
│  ├─ endpoint/AssistantEndpoint.java   # Console API 路由與錯誤處理
│  └─ service/
│     ├─ AiAssistantService.java        # 驗證、流程協調、狀態查詢
│     ├─ AiFoundationLanguageModelClient.java # ExtensionGetter + AI Foundation 呼叫
│     ├─ LanguageModelClient.java       # 外掛內部的模型呼叫邊界
│     ├─ AiResponseSchema.java          # 結構化輸出 JSON Schema
│     ├─ AiPromptBuilder.java           # 系統提示與範圍提示
│     ├─ AiResponseParser.java          # 結構化輸出解析與 action 正規化
│     ├─ CoverImageService.java         # 封面生成驗證與流程協調
│     ├─ AiFoundationImageModelClient.java # AI Foundation 圖片模型呼叫
│     ├─ CoverPromptBuilder.java        # 封面圖片提示詞
│     └─ HtmlSanitizer.java             # HTML 清理
├─ src/main/resources/
│  ├─ plugin.yaml                       # 外掛 manifest 與 ai-foundation 依賴
│  ├─ logo.svg                          # 外掛圖示
│  └─ extensions/
│     ├─ settings.yaml                  # Halo 設定表單（aiModelSelector）
│     └─ roleTemplate.yaml              # 權限角色範本
├─ src/test/java/                       # Java 單元測試
└─ ui/
   ├─ package.json
   ├─ vite.config.ts                    # Halo UI plugin bundler 設定
   └─ src/
      ├─ index.ts                       # definePlugin 與編輯器擴充點註冊
      ├─ api/assistant.ts               # 文章編輯 API
      ├─ api/cover.ts                   # 封面生成 API 與媒體庫上傳
      ├─ editor/
      │  ├─ extension.ts                # 工具列與浮動選單擴充
      │  ├─ controller.ts               # 側邊欄狀態、選取範圍、封面流程
      │  ├─ cover.ts                     # 同步 Halo 原生封面欄位
      │  └─ types.ts
      ├─ components/
      │  ├─ AiAssistantPanel.vue        # 側邊欄 UI
      │  └─ icons.ts
      └─ utils/html.ts                  # HTML 轉純文字、段落處理
```

## 開發與測試

### 執行完整建置與測試

```powershell
.\gradlew.bat build
```

這會依序執行：

- Java 編譯與 Java 單元測試（56 個）
- 前端型別檢查與單元測試（12 個）
- Vite 建置 Console UI
- 將 UI 資源打包進外掛 JAR

### 前端開發

```bash
cd ui
pnpm install
pnpm dev
```

`pnpm dev` 會用 Vite watch 模式建置 UI。若要單獨執行：

```bash
pnpm type-check
pnpm test:unit
pnpm build
```

### 使用 Halo 開發伺服器

若本機已安裝 Docker：

```powershell
.\gradlew.bat haloServer
```

Gradle 會啟動 Halo 2.28.0 開發容器並載入目前外掛（預設連接埠 `8091`，管理員帳號密碼為 `admin` / `admin`）。若不用 Docker，可將 Halo 的 `halo.plugin.runtime-mode` 設為 `development`，並用 `halo.plugin.fixedPluginPath` 指向本專案目錄。

### 測試環境備註

- `ui/pnpm-workspace.yaml` 設定 `verifyDepsBeforeRun: false`，避免 pnpm 在修改 `package.json` 後執行指令時自動重跑安裝。
- Windows 上若專案路徑包含中文或空格，Gradle 的測試 worker classpath argfile 可能發生編碼問題；`build.gradle` 會在偵測到非 ASCII 路徑時，透過系統暫存目錄的 pathing JAR 載入專案輸出目錄，讓 `gradlew test` 仍可正常執行。

### 為什麼選了不同風格，圖片還是很像？

Halo AI Foundation 的圖片生成 API（`GenerateImageRequest`）目前沒有獨立的 `style` 欄位，外掛只能把風格寫進提示詞。因此：

1. 外掛會把所選風格放在提示詞最前面，並將容易造成通用科技插畫的項目放進負向提示詞。
2. 生成結果下方可展開「查看本次送出的風格與提示詞」，確認前端送出的風格是否正確。
3. 若提示詞已包含正確風格但圖片仍固定成同一種樣子，通常是 AI Foundation 中所選圖片模型不支援負向提示詞、忽略風格描述，或供應商端有固定的預設風格；請在 AI Foundation 改選其他支援 text-to-image 的圖片模型，或直接在「想要的畫面」描述具體媒材、光線與構圖。

## 已知限制

- 全文起草與全文修改使用串流生成；選取段落與只討論不改文的回覆仍採一次性結果與預覽流程。
- 即時寫入需要所選語言模型與供應商支援串流輸出；若模型不支援，會由 AI Foundation 回報錯誤。
- 需要 Halo AI Foundation 1.0.0 以上、低於 2.0.0。
- 模型是否支援結構化輸出、特定參數或較長上下文，取決於 AI Foundation 中選擇的模型與供應商設定。
- 不包含圖片編輯（image-to-image）或 Vision 分析；封面圖生成使用 AI Foundation 的 text-to-image 模型。
- AI 思考摘要取決於所選模型是否透過 AI Foundation 回傳 reasoning；部分模型只提供最終答案，此時僅顯示外掛的執行步驟摘要。
- 全文修改會替換文章主體 HTML；即時寫入時請確認目前游標不在文章中，完成後仍可用「復原」還原。
- 對話紀錄只保留在目前編輯器工作階段，重新整理頁面後會清空。
- 外掛版本以 Halo 2.28.0 與 AI Foundation 1.0.0 為目標；較舊版本可能缺少 `@halo-dev/ui-shared`、AI Foundation Java API 或 2.28 版編輯器擴充 API。

## 授權

GPL-3.0 License，詳見 [LICENSE](LICENSE)。


# 1.1.0 新增：AI 封面圖生成

除了文章編輯側邊欄，1.1.0 加入了完整的文章封面圖生成流程：

- 使用 Halo AI Foundation 的 **圖片生成模型**（`image-generation`），不自行串接圖片供應商。
- 在側邊欄切換到「生成封面」，可輸入畫面描述、選擇視覺風格與圖片比例。
- 可留空描述，AI 會根據文章標題與內文自動構思。
- 產生後先顯示預覽，按下「套用為文章封面」才會：
  1. 將圖片存入 Halo 媒體庫；
  2. 透過 Halo 預設編輯器的 `v-model:cover` 更新目前文章封面；
  3. 保留 Halo 原生封面預覽與文章儲存流程。
- 圖片生成 API 只回傳圖片資料，不會直接修改文章或繞過媒體庫權限。
- 支援 AI Foundation 的 `BASE64` / `URL` 回傳格式；URL 圖片會由後端限制為 HTTP(S) 並下載後轉為媒體庫檔案，包含圖片格式檢查、15 MB 上限、停止生成與友善錯誤訊息。
- 若所選圖片模型不支援指定比例或負向提示詞，會顯示 AI Foundation 回傳的調整提示，不會讓整個流程失敗。
- 封面圖生成可在外掛設定中獨立啟用/停用，並使用 `aiModelSelector` 選擇圖片模型。

## 系統需求更新

封面圖生成沿用相同的 Halo 2.28+ 與 AI Foundation 1.x 需求；另需一個支援 text-to-image 的圖片生成模型。

若只使用文章編輯，不需要圖片生成模型；若要使用封面圖功能，請在 AI Foundation 新增支援 text-to-image 的模型，並在外掛的「封面圖生成」設定中選擇模型，或留空使用 AI Foundation 預設圖片模型。

## 封面圖 API

`POST /apis/console.api.halo-ai-editor.halo.run/v1alpha1/cover/-/generate`

請求：

```json
{
  "instruction": "清晨桌面上的一杯手沖咖啡，柔和自然光，留白構圖",
  "title": "慢慢喝一杯咖啡",
  "excerpt": "文章內容摘要",
  "locale": "zh-TW",
  "style": "editorial",
  "aspectRatio": "16:9"
}
```

回應：

```json
{
  "model": "my-image-model",
  "mediaType": "image/png",
  "filename": "halo-ai-cover-123456789.png",
  "base64": "...",
  "url": "",
  "prompt": "完整圖片提示詞",
  "style": "editorial",
  "aspectRatio": "16:9",
  "warnings": []
}
```

回應中的圖片只會暫存在瀏覽器工作階段；按下套用時才上傳到 Halo 媒體庫，並更新目前文章封面欄位。

## 封面圖相關原始碼

```text
src/main/java/run/halo/haloai/
├─ config/CoverSettings.java
├─ dto/CoverGenerateRequest.java
├─ dto/CoverGenerationResponse.java
├─ service/AiFoundationImageModelClient.java
├─ service/CoverImageService.java
├─ service/CoverPromptBuilder.java
└─ service/ImageGenerationClient.java

ui/src/
├─ api/cover.ts
├─ editor/cover.ts
└─ components/AiAssistantPanel.vue
```


















# 1.2.0 新增：從零起草與即時寫入

## 使用方式

### 空白文章直接起草

- 空白文章不再顯示「文章目前是空的」錯誤。
- 輸入主題或完整指示後，AI 會直接產生完整文章 HTML。
- 適合用來起草新文章、整理想法或先產生初稿再人工修訂。

### 即時看到 AI 寫入

- 側邊欄右下角的「即時寫入」開關預設開啟。
- 全文修改與從零起草會使用 AI Foundation 的 `streamText()` 串流輸出。
- 後端會將模型輸出的 HTML 片段即時轉成安全的快照，前端逐段寫入 Tiptap 編輯器。
- 生成期間，編輯器最後一個區塊會顯示藍色標記與「AI 正在即時寫入」提示。
- 完成後會建立可復原的修改紀錄，按訊息上的「復原」即可還原原文。
- 停止或發生錯誤時，會還原生成前的文章內容。

## 即時串流 API

`POST /apis/console.api.halo-ai-editor.halo.run/v1alpha1/assistant/-/stream`

請求格式與 `/assistant/-/chat` 相同，但此端點回傳 `text/event-stream`：

```text
data: {"type":"status","message":"正在理解指示並讀取文章上下文"}

data: {"type":"reasoning","reasoning":"先分析文章上下文與段落結構","chars":15}

data: {"type":"snapshot","html":"<h2>文章標題</h2><p>內容...","chars":24}

data: {"type":"done","html":"<h2>文章標題</h2><p>完整內容</p>","chars":24,"reasoning":"先分析文章上下文與段落結構"}

```

事件類型：

- `status`：目前執行階段，例如理解指示、模型思考、正在產生內容。
- `reasoning`：模型透過 AI Foundation 回傳的思考摘要快照。
- `snapshot`：目前安全的 HTML 快照，前端用來即時更新編輯器。
- `done`：完整且已清理的文章 HTML，並附帶最終思考摘要。
- `error`：友善錯誤訊息，前端會還原原本文章內容。

## 即時寫入相關原始碼

```text
src/main/java/run/halo/haloai/
├─ dto/AssistantStreamEvent.java
├─ endpoint/AssistantEndpoint.java       # POST assistant/-/stream (SSE)
├─ service/AiAssistantService.java       # 驗證空白文章與串流流程
├─ service/AiFoundationLanguageModelClient.java # AI Foundation streamText()
├─ service/AiPromptBuilder.java          # 從零起草與即時寫入提示詞
├─ service/StreamingHtmlFormatter.java   # 累積 HTML、清理與字數計算
└─ service/HtmlSanitizer.java

ui/src/
├─ api/stream.ts                         # fetch SSE 解析與錯誤處理
├─ editor/controller.ts                  # 即時套用快照、停止、還原、復原
├─ editor/types.ts                       # AssistantStreamEvent 與即時狀態
└─ components/AiAssistantPanel.vue       # 即時寫入開關與狀態提示
```

# 1.2.1 修正：封面風格沒有明顯變化

- 將視覺風格移到圖片提示詞最前面，並明確標示為最高優先的視覺語言。
- 依風格提供更具體的媒材、光線、構圖與色調描述，降低模型落入通用科技插畫的機率。
- 將容易誘發通用科技風的排除項目移到 AI Foundation 的 `negativePrompt`，避免在正向提示詞中反而提醒模型畫出機器人、盾牌、筆記型電腦與檢查清單。
- 側邊欄新增「這次的封面」風格標籤與可展開的本次提示詞，方便確認實際送出的內容。
- 明確區分「目前封面」與「這次的封面」：新圖必須按「套用為文章封面」並儲存文章才會取代目前封面。

# 1.3.0 新增：AI 思考摘要與即時進度

- 語言模型呼叫會讀取 AI Foundation 的 `reasoningText` / `ReasoningPart`，並隨 AI 回覆顯示可展開的思考摘要。
- 即時寫入改用 AI Foundation 的 `StreamTextResult.fullStream()`，同時接收 `REASONING_DELTA` 與 `TEXT_DELTA`。
- 串流期間會顯示「理解指示 → 模型思考 → 產生內容」等階段，並即時更新思考摘要。
- 若所選模型支援 reasoning history，會透過 `ReasoningOptions.enabled()` 要求模型提供思考摘要；不支援時自動退回執行步驟摘要。
- 一般回覆、選取段落修改與即時全文寫入皆支援思考摘要顯示。

# 1.3.1 修正：送出訊息後沒有反應

- 修正 `sendMessage()` 未設定 `state.loading = true` 的問題。
- 送出後現在會立即顯示「AI 正在思考並整理修改…」與計時，並提供停止按鈕。
- 載入期間會阻擋重複送出，避免同一段指示被送出多次。
- 新增前端回歸測試，確認載入狀態、重複送出防護與思考摘要寫入正常。

# 1.3.2 新增：編輯已送出的訊息

- 使用者訊息新增「編輯」按鈕，可修正錯字後重新送出。
- 送出編輯後會移除原訊息與其後回覆，避免舊回覆與新指示混在一起。
- 編輯時顯示提示列，可取消編輯。
- 新增前端測試，驗證編輯訊息、移除舊回覆與重新送出的流程。
