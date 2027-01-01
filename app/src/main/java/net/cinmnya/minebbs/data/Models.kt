package net.cinmnya.minebbs.data

data class CarouselItem(
    val image: String,
    val link: String
)

data class FeaturedItem(
    val title: String,
    val link: String,
    val excerpt: String,
    val author: String?,
    val date: String?,
    val replies: String?,
    val icon: String? = null,
    val isResource: Boolean = false,
    val rating: String? = null
)

data class HomeNode(
    val id: String,
    val title: String,
    val url: String,
    val description: String?,
    val stats: String?,
    val latestTitle: String?,
    val latestUrl: String?,
    val latestAuthor: String?,
    val latestDate: String?,
    val avatar: String?,
    val isCategory: Boolean,
    val icon: String? = null
)

data class HomeCategory(
    val id: String,
    val title: String,
    val description: String?,
    val nodes: List<HomeNode>
)

data class LatestThread(
    val title: String,
    val url: String,
    val prefix: String?,
    val author: String?,
    val date: String?,
    val replies: String?,
    val forum: String?,
    val avatar: String?
)

data class LatestResource(
    val title: String,
    val url: String,
    val icon: String?,
    val labels: List<String>,
    val blurb: String?,
    val author: String?,
    val date: String?
)

data class HomeData(
    val carousel: List<CarouselItem>,
    val featured: List<FeaturedItem>,
    val categories: List<HomeCategory>,
    val latestThreads: List<LatestThread>,
    val latestResources: List<LatestResource> = emptyList(),
    val latestReplies: List<LatestThread> = emptyList(),
    val sign: DailySign? = null,
    val featuredUrl: String? = null,
    val carouselApplyUrl: String? = null
)

/** 首页「每日签到」卡片状态。未签到时 form 是站点给的签到表单；游客或已签到时可能为空。 */
data class SignForm(
    val action: String,
    val token: String,
    val hidden: Map<String, String> = emptyMap()
)

data class DailySign(
    val signed: Boolean,
    val todayCount: String? = null,
    val signDays: String? = null,
    val monthReward: String? = null,
    val message: String? = null,
    val form: SignForm? = null
)

data class ThreadSummary(
    val title: String,
    val url: String,
    val prefix: String?,
    val author: String?,
    val date: String?,
    val replies: String?,
    val views: String?,
    val sticky: Boolean,
    val avatar: String?,
    val deleted: Boolean = false
)

data class ForumData(
    val title: String,
    val description: String?,
    val threads: List<ThreadSummary>,
    val nextPageUrl: String?,
    val nodes: List<HomeNode> = emptyList(),
    val isCategory: Boolean = false
)

data class ModAction(
    val label: String,
    val url: String,
    val isSwitch: Boolean = false,
    val isOverlay: Boolean = false
)

data class Post(
    val id: String,
    val author: String,
    val avatar: String?,
    val userTitle: String?,
    val date: String?,
    val floor: String?,
    val bodyHtml: String,
    val reactions: String?,
    val isStarter: Boolean,
    val modActions: List<ModAction> = emptyList(),
    val authorUrl: String? = null,
    val deletedNotice: String? = null
)

data class ThreadData(
    val id: String,
    val title: String,
    val prefix: String?,
    val author: String?,
    val date: String?,
    val posts: List<Post>,
    val nextPageUrl: String?,
    val modActions: List<ModAction> = emptyList(),
    val xfToken: String = "",
    val authorUrl: String? = null,
    val authorAvatar: String? = null,
    val deletedNotice: String? = null,
    val prevPageUrl: String? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 1
)

data class ResourceSummary(
    val title: String,
    val url: String,
    val icon: String?,
    val labels: List<String>,
    val price: String?,
    val version: String?,
    val author: String?,
    val category: String?,
    val blurb: String?,
    val rating: String?,
    val ratingCount: String?,
    val downloads: String?,
    val updated: String?
)

data class FeaturedResource(
    val title: String,
    val url: String,
    val icon: String?,
    val blurb: String?,
    val author: String?,
    val date: String?,
    val rating: String?
)

data class ResourceCategory(
    val title: String,
    val url: String,
    val count: String? = null,
    val depth: Int = 0
)

data class ResourceListData(
    val items: List<ResourceSummary>,
    val nextPageUrl: String?,
    val title: String = "资源",
    val featured: List<FeaturedResource> = emptyList(),
    val categories: List<ResourceCategory> = emptyList(),
    val postUrl: String? = null
)

/** 新建私信页面的表单。recipientsName / titleName 用站点真实的字段名，避免字段改名后提交失败。 */
data class ConversationForm(
    val action: String,
    val token: String,
    val hidden: Map<String, String> = emptyMap(),
    val recipientsName: String = "recipients",
    val recipientsValue: String = "",
    val titleName: String = "title",
    val hasMessageField: Boolean = true,
    val upload: AttachmentSlot? = null
)

/** 页面上附件上传入口的信息：上传地址（含 hash）、校验 token、允许的扩展名。 */
data class AttachmentSlot(
    val uploadUrl: String,
    val token: String,
    val accept: List<String> = emptyList()
)

/** 上传成功后站点返回的附件信息。 */
data class UploadedAttachment(
    val id: String = "",
    val name: String = "",
    val link: String? = null,
    val thumbUrl: String? = null
)

/** 通用原生表单字段，用于注册、找回密码等站点页面。 */
data class FormField(
    val name: String,
    val type: String,
    val label: String,
    val value: String = "",
    val required: Boolean = false,
    val placeholder: String = "",
    val options: List<SelectOption> = emptyList()
)

data class GenericForm(
    val action: String,
    val method: String,
    val title: String,
    val description: String?,
    val fields: List<FormField>,
    val hidden: Map<String, String> = emptyMap(),
    val submitLabel: String = "提交",
    val hasCaptcha: Boolean = false,
    val message: String? = null,
    val pageUrl: String = "",
    val hasFileUpload: Boolean = false
)

/** 发布资源前的分类选择页（/resources/add/）。 */
data class ResourceChooserItem(
    val title: String,
    val description: String?,
    val count: String?,
    val url: String
)

data class ResourceChooser(
    val title: String,
    val items: List<ResourceChooserItem>
)

data class ResourceField(
    val name: String,
    val value: String
)

data class ResourceData(
    val id: String,
    val title: String,
    val prefix: String?,
    val version: String?,
    val icon: String?,
    val author: String?,
    val created: String?,
    val tags: List<String>,
    val fields: List<ResourceField>,
    val bodyHtml: String,
    val downloadUrl: String?,
    val downloadLabel: String?,
    val discussUrl: String?,
    val authorUrl: String? = null,
    val authorAvatar: String? = null
)

data class LoginLink(
    val label: String,
    val url: String
)

data class LoginForm(
    val token: String,
    val hasCaptcha: Boolean,
    val providers: List<LoginLink> = emptyList(),
    val registerUrl: String? = null,
    val resetLinks: List<LoginLink> = emptyList()
)

/** 两步验证的方式，例如验证器应用（totp）、邮箱验证码（email）、备份代码（backup）。 */
data class TwoStepProvider(
    val id: String,
    val label: String,
    val webOnly: Boolean = false,
    val active: Boolean = false,
    val link: String? = null
)

/** 两步验证页上的一个输入项。目前站点标准方式只有一个 code 字段。 */
data class TwoStepField(
    val name: String,
    val label: String? = null,
    val numeric: Boolean = false,
    val maxLength: Int? = null,
    val placeholder: String? = null
)

/** 两步验证（登录第二步）的页面状态，解析自 /login/two-step。 */
data class TwoStepChallenge(
    val action: String,
    val token: String = "",
    val hidden: Map<String, String> = emptyMap(),
    val providers: List<TwoStepProvider> = emptyList(),
    val providerId: String = "",
    val providerLabel: String = "",
    val fields: List<TwoStepField> = emptyList(),
    val instruction: String? = null,
    val email: String? = null,
    val trustSupported: Boolean = false,
    val trustChecked: Boolean = false,
    val error: String? = null,
    val pageUrl: String = "",
    val requiresWeb: Boolean = false,
    val webReason: String? = null,
    val lostUrl: String? = null
)

data class AccountInfo(
    val username: String?,
    val avatar: String?,
    val userId: String? = null,
    val profileUrl: String? = null,
    val isModerator: Boolean = false,
    val moderatorPanelUrl: String? = null,
    val approvalQueueUrl: String? = null,
    val approvalQueueCount: Int = 0
)

data class AlertItem(
    val title: String,
    val url: String,
    val who: String?,
    val date: String?,
    val snippet: String?,
    val avatar: String? = null,
    val unread: Boolean = false,
    val id: String = ""
)

data class ConversationItem(
    val title: String,
    val url: String,
    val participants: String?,
    val date: String?,
    val unread: Boolean,
    val avatar: String? = null,
    val replies: Int? = null,
    val id: String = ""
)

data class ConversationMessage(
    val id: String,
    val author: String,
    val avatar: String?,
    val userTitle: String?,
    val date: String?,
    val bodyHtml: String,
    val isMine: Boolean,
    val authorUrl: String? = null
)

data class ConversationData(
    val url: String,
    val title: String,
    val participants: String?,
    val messages: List<ConversationMessage>,
    val closed: Boolean,
    val replyForm: ReplyForm?
)

data class MemberStat(
    val label: String,
    val value: String,
    val url: String? = null
)

data class MemberTab(
    val label: String,
    val url: String
)

data class MemberPost(
    val author: String,
    val avatar: String?,
    val date: String?,
    val body: String,
    val authorUrl: String? = null
)

data class MemberData(
    val name: String,
    val avatar: String?,
    val banners: List<String>,
    val userTitle: String?,
    val blurb: String?,
    val registered: String?,
    val online: String?,
    val lastSeen: String?,
    val stats: List<MemberStat>,
    val tabs: List<MemberTab>,
    val messageUrl: String?,
    val url: String,
    val bannerUrl: String? = null,
    val profilePosts: List<MemberPost> = emptyList(),
    val followUrl: String? = null,
    val followLabel: String? = null,
    val isFollowing: Boolean = false,
    val ignoreUrl: String? = null,
    val ignoreLabel: String? = null,
    val isIgnoring: Boolean = false,
    val xfToken: String = "",
    val musicUrl: String? = null,
    val musicTitle: String? = null
)

data class SelectOption(
    val value: String,
    val label: String
)

data class SearchForm(
    val action: String,
    val token: String,
    val searchType: String,
    val order: String
)

data class SearchItem(
    val title: String,
    val url: String,
    val snippet: String?,
    val author: String?,
    val date: String?,
    val meta: String?
)

data class SearchOutcome(
    val ok: Boolean,
    val message: String?,
    val items: List<SearchItem>,
    val resultUrl: String?
)

data class FormResult(
    val ok: Boolean,
    val message: String?,
    val nextUrl: String?,
    val needWeb: Boolean = false
)

data class ReplyForm(
    val action: String,
    val token: String,
    val hidden: Map<String, String>,
    val upload: AttachmentSlot? = null
)

data class PostThreadForm(
    val action: String,
    val token: String,
    val hidden: Map<String, String>,
    val prefixes: List<SelectOption>,
    val licenses: List<SelectOption>,
    val hasSourceUrl: Boolean,
    val types: List<SelectOption> = emptyList(),
    val defaultType: String = "discussion",
    val hasPollFields: Boolean = false,
    val hasRedPacket: Boolean = false,
    val currencies: List<SelectOption> = emptyList(),
    val hasReward: Boolean = false,
    val rewardCurrencies: List<SelectOption> = emptyList(),
    val paymentPasswordSet: Boolean = true,
    val paymentPasswordUrl: String? = null,
    val upload: AttachmentSlot? = null
)

/** 通用原生页面的列表项，用于会员的近期信息、资源、勋章、背包等子页面。 */
data class SimpleItem(
    val title: String,
    val url: String? = null,
    val subtitle: String? = null,
    val snippet: String? = null,
    val meta: String? = null,
    val icon: String? = null,
    val badge: String? = null
)

data class SimplePage(
    val title: String,
    val items: List<SimpleItem> = emptyList(),
    val pairs: List<Pair<String, String>> = emptyList(),
    val paragraphs: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = items.isEmpty() && pairs.isEmpty() && paragraphs.isEmpty()
}

/** 账户详情里的自定义资料字段（BiliBili、Xbox、GitHub、QQ 等）。 */
data class AccountField(
    val name: String,
    val label: String,
    val value: String,
    val isUrl: Boolean
)

data class AccountDetails(
    val action: String,
    val token: String,
    val username: String,
    val usernameNote: String?,
    val phone: String?,
    val phoneChangeUrl: String?,
    val email: String?,
    val emailChangeUrl: String?,
    val avatar: String?,
    val avatarChangeUrl: String?,
    val birthday: String?,
    val birthdayNote: String?,
    val receiveNews: Boolean,
    val activitySummary: Boolean,
    val showBirthday: Boolean,
    val showBirthYear: Boolean,
    val location: String,
    val website: String,
    val about: String,
    val customFields: List<AccountField>
)

/** 版主面板顶部指标卡片（审批队列、在线用户、在线总数等）。 */
data class ModMetric(
    val value: String,
    val label: String,
    val url: String? = null
)

data class ModNavItem(
    val label: String,
    val url: String,
    val selected: Boolean = false
)

data class ModNavGroup(
    val title: String,
    val items: List<ModNavItem>
)

/** 版主面板与子页的通用表格行（近期封禁、近期警告、版主日志等）。 */
data class ModTableRow(
    val primary: String,
    val primaryUrl: String? = null,
    val avatar: String? = null,
    val cells: List<Pair<String, String>> = emptyList(),
    val actionLabel: String? = null,
    val actionUrl: String? = null
)

data class ModSection(
    val title: String,
    val rows: List<ModTableRow>,
    val emptyMessage: String? = null
)

data class ModeratorPanelData(
    val title: String,
    val metrics: List<ModMetric>,
    val navGroups: List<ModNavGroup>,
    val sections: List<ModSection>
)

data class ModeratorSubPageData(
    val title: String,
    val url: String,
    val rows: List<ModTableRow> = emptyList(),
    val sections: List<ModSection> = emptyList(),
    val simpleItems: List<SimpleItem> = emptyList(),
    val emptyMessage: String? = null,
    val nextPageUrl: String? = null,
    val prevPageUrl: String? = null
)

/** 审批队列中的单条待审记录。 */
data class ApprovalQueueItem(
    val id: String,
    val fieldName: String,
    val title: String,
    val url: String? = null,
    val typeLabel: String? = null,
    val author: String? = null,
    val authorUrl: String? = null,
    val date: String? = null,
    val snippet: String? = null,
    val actions: List<SelectOption> = emptyList(),
    val defaultAction: String = "",
    val reasonFieldName: String? = null
)

data class ApprovalQueueData(
    val title: String,
    val action: String,
    val token: String,
    val hidden: Map<String, String> = emptyMap(),
    val items: List<ApprovalQueueItem> = emptyList(),
    val emptyMessage: String? = null,
    val filterUrl: String? = null
)
