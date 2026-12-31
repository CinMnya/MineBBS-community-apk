# MineBBS 社区

MineBBS 的第三方安卓客户端，非官方项目，用 Kotlin 和 Jetpack Compose 写的。

项目没有服务端。App 直接请求 minebbs.com，把论坛页面解析成原生界面；遇到需要执行网页脚本的地方（比如安全验证、复杂编辑器）就在内嵌的 WebView 里处理。账号密码和 Cookie 只发给 minebbs.com，不经过别的地方。

## 功能

- 首页：轮播、精选、分类、最新主题、最新资源和最新回复
- 版块列表、资源列表、资源详情；资源可以在应用内直接下载，文件存到 `Download/MineBBS/`，下载完能打开或分享
- 帖子页：整页 WebView 渲染，适配浅色和深色，可以分享或者用浏览器打开
- 原生登录，遇到验证码或两步验证会切到网页里完成
- 站内搜索，分全部、主题、资源
- 发帖和回帖：标题、正文、前缀、版权许可、原帖地址、主题类型、投票、关注主题，支持添加附件
- 通知列表、私信列表；私信会话是聊天气泡界面，底部直接输入发送，支持附件，默认按普通文本发送，需要时再开 Markdown
- 版主面板、审批队列、搜索用户、用户备注和帖子内版主操作（来自 Benxp 的拉取请求）
- 会员资料页：背景图、身份徽章和留言；修改头像也做成了原生页面
- 每日签到、资源分类、轮播图入口、多账号切换
- 设置：深色模式、默认 Markdown、仅 Wi-Fi 加载图片、清除缓存
- 我的 - 关于：版本信息、检查更新、开源信息、致谢和官方群聊
- Markdown：论坛的 Markdown 要包在 `[MD]...[/MD]` 里，客户端发帖时能自动包上，也能在本地把 `[MD]` 渲染出来

## 实现上的几个点

界面是 Compose + Material 3，底部五个 Tab，浅色深色两套主题，主色是黑白高对比。

网络用 OkHttp，Cookie 和系统 CookieManager 是打通的：网页里过了验证拿到的 Cookie，原生请求也能直接用。论坛的防护偶尔会返回一个 JS 验证页，这种情况会弹个页面让 WebView 跑一下验证再继续。

帖子、资源的正文直接用关掉 JS 的 WebView 整页展示，这样引用、代码块、表格、图片这些复杂排版不用重写，滚动也正常。私信消息用 Compose 原生气泡显示，正文里的常见 HTML 用 `AnnotatedString.fromHtml` 转成可点的文本，图片单独用 Coil 加载。正文里的脚本、事件属性和 `javascript:` 链接会先清掉。点站内链接会转给原生页面，外链交给系统浏览器。

发帖、回帖、搜索这些不是模拟点击，是先把页面里的表单和 `_xfToken` 读出来，再按帖子真实提交的字段发 POST，失败时把论坛返回的错误提示显示出来。

附件上传走站点的 `/attachments/upload` 接口：选好文件就传，上传时带的是页面表单里那个 `attachment_hash`，发送时再带着同一个 hash 提交，服务器就把附件挂到这条帖子或私信上。

Markdown 渲染用的是 commonmark 加表格、删除线、自动链接扩展，原始 HTML 会转义。

测试有 79 项（这次合进来的新功能还没补测试），样本是脱敏后放在 `app/src/test/resources/samples/` 的。

## 构建

需要 JDK 17+ 和 Android SDK（Platform 37 / `platforms;android-37.2`，Build-Tools 37.0.0）。在根目录建 `local.properties` 写上 `sdk.dir=...`。

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

打包 release 需要自己的签名。新建 `keystore/signing.properties`：

```properties
storeFile=your-release.keystore
storePassword=******
keyAlias=yourAlias
keyPassword=******
```

把 keystore 放进 `keystore/` 后执行 `./gradlew assembleRelease`。这个目录在 `.gitignore` 里，不要提交上去。没配签名的话也能构建，只是产物没签名，装不上。

## 下载与更新

Releases 里直接放的就是 APK，不用解压。每个版本签名一致，可以直接覆盖安装，登录状态和设置不会丢。

在「我的 - 关于」里可以检查更新，也可以在应用内直接下载并调起系统安装。检查更新会同时请求 Cloudflare Pages 上的 `latest.json` 和 GitHub Release，哪个先返回有效结果就用哪个；下载失败会自动换下一个地址重试，安装包带 SHA-256 校验。

## 还没做的

- 论坛页面结构变了的话，解析可能要跟着改
- 点赞、引用、举报、打赏、领取红包、富文本编辑器这些还是走内嵌网页
- 首页没有下拉刷新，切换 Tab 或重新进入会刷新
- 没有推送和离线缓存，没有官方接口授权，别拿它高频请求

## 说明

这是个人项目，和 MineBBS 官方没有关系。论坛内容和页面素材版权归 MineBBS 和原作者，这里只用于学习交流。

## 许可

MIT License，见 [LICENSE](LICENSE)。
