"""校园信息智能订阅系统 - PyQt5 审核客户端

功能:
1. 管理员登录(默认 admin / 123456)
2. 待审核公告列表 + AI 解析结果 + 通过/驳回
3. 内嵌 QWebEngineView 加载 Vue 可视化大屏
4. 调用 AI 接口预览分类 / 摘要 / 截止时间 / 重复检测

运行: python main.py
依赖: pip install -r requirements.txt
"""
import sys
from urllib.parse import urlparse

from PyQt5.QtCore import QCoreApplication, Qt, QThread, QTimer, QUrl, pyqtSignal
from PyQt5.QtGui import QFont
from PyQt5.QtWidgets import (
    QApplication, QDialog, QFormLayout, QHBoxLayout, QLabel,
    QLineEdit, QListWidget, QListWidgetItem, QMainWindow, QMessageBox, QPushButton,
    QSplitter, QTabWidget, QTextBrowser, QTextEdit, QVBoxLayout, QWidget,
    QInputDialog,
)

try:
    from PyQt5.QtWebEngineWidgets import QWebEngineProfile, QWebEngineView
    HAS_WEB = True
except Exception:  # 未安装 QtWebEngine 时给出提示, 不影响其他功能
    HAS_WEB = False

try:
    from PyQt5.QtWebEngineCore import QWebEngineUrlRequestInterceptor
except Exception:
    try:
        from PyQt5.QtWebEngineWidgets import QWebEngineUrlRequestInterceptor
    except Exception:  # 旧版本 QtWebEngine 无请求拦截能力
        QWebEngineUrlRequestInterceptor = None

import config
from api_client import ApiClient


def _origin(url):
    """提取 URL 的 scheme://host:port, 用于判定是否为本系统地址。"""
    parsed = urlparse(url)
    if not parsed.scheme or not parsed.netloc:
        return ""
    return f"{parsed.scheme}://{parsed.netloc}".lower()


TRUSTED_ORIGINS = {_origin(config.FRONTEND_URL), _origin(config.API_BASE)}


if QWebEngineUrlRequestInterceptor is not None:
    class AuthHeaderInterceptor(QWebEngineUrlRequestInterceptor):
        """向内嵌大屏发往前端/后端的请求注入 Authorization 头, 避免 token 出现在 URL。"""

        def __init__(self, token_provider, parent=None):
            super().__init__(parent)
            self._token_provider = token_provider

        def interceptRequest(self, info):
            token = self._token_provider()
            if not token:
                return
            url = info.requestUrl()
            if _origin(url.toString()) not in TRUSTED_ORIGINS:
                return
            info.setHttpHeader(b"Authorization", f"Bearer {token}".encode("utf-8"))


QSS = """
QWidget { font-size: 13px; font-family: 'Microsoft YaHei'; }
QMainWindow, QDialog { background: #f4f6fb; }
QListWidget {
    background: #ffffff; border: 1px solid #e5e9f2; border-radius: 8px; padding: 6px;
}
QListWidget::item { padding: 10px 8px; border-bottom: 1px solid #f0f3fa; }
QListWidget::item:selected { background: #eef3ff; color: #1f2937; border-radius: 6px; }
QPushButton {
    background: #2f6bff; color: #ffffff; border: none; border-radius: 6px; padding: 7px 16px;
}
QPushButton:hover { background: #1f57e0; }
QPushButton#ghost { background: #eef3ff; color: #2f6bff; }
QPushButton#danger { background: #f56c6c; }
QTextBrowser, QTextEdit, QLineEdit {
    background: #ffffff; border: 1px solid #e5e9f2; border-radius: 8px; padding: 6px;
}
QTabWidget::pane { border: 1px solid #e5e9f2; border-radius: 8px; background: #ffffff; }
QTabBar::tab { padding: 8px 18px; background: #eef1f8; border-radius: 6px; margin-right: 4px; }
QTabBar::tab:selected { background: #2f6bff; color: #ffffff; }
"""


class AiPreviewWorker(QThread):
    """后台线程调用 AI 接口, 避免网络/模型推理阻塞界面。"""

    ok = pyqtSignal(dict)
    failed = pyqtSignal(str)

    def __init__(self, api, title, content, exclude_id=None, parent=None):
        super().__init__(parent)
        self.api = api
        self.title = title
        self.content = content
        self.exclude_id = exclude_id

    def run(self):
        try:
            ai = self.api.ai_preview(self.title, self.content)
            ai["duplicateResult"] = self.api.duplicate(self.title, self.content, self.exclude_id)
            self.ok.emit(ai)
        except Exception as e:
            self.failed.emit(str(e))


class LoginDialog(QDialog):
    def __init__(self):
        super().__init__()
        self.setWindowTitle("校园信息智能订阅系统 - 审核端登录")
        self.setFixedSize(380, 240)
        self.api = ApiClient()

        layout = QVBoxLayout(self)
        title = QLabel("审核客户端")
        title.setFont(QFont("Microsoft YaHei", 16, QFont.Bold))
        layout.addWidget(title)
        tip = QLabel("默认账号 admin / 123456")
        tip.setStyleSheet("color:#7b8794;")
        layout.addWidget(tip)

        form = QFormLayout()
        self.username = QLineEdit(config.DEFAULT_USERNAME)
        self.password = QLineEdit(config.DEFAULT_PASSWORD)
        self.password.setEchoMode(QLineEdit.Password)
        form.addRow("用户名", self.username)
        form.addRow("密码", self.password)
        layout.addLayout(form)

        btn = QPushButton("登录")
        btn.clicked.connect(self.do_login)
        layout.addWidget(btn)

    def do_login(self):
        try:
            self.api.login(self.username.text().strip(), self.password.text().strip())
            self.accept()
        except Exception as e:
            QMessageBox.critical(self, "登录失败", str(e))


class MainWindow(QMainWindow):
    def __init__(self, api, user):
        super().__init__()
        self.api = api
        self.user = user
        self.notices = []
        self._worker = None
        self._pending_preview = None
        self.setWindowTitle(f"校园信息智能订阅系统 - 审核客户端（{user.get('realName')}）")
        self.resize(1360, 860)
        self.setStyleSheet(QSS)

        # 先安装请求头拦截器, 再创建 QWebEngineView
        self._url_token_fallback = not self._install_request_interceptor()

        splitter = QSplitter(Qt.Horizontal)
        splitter.addWidget(self.build_left())
        splitter.addWidget(self.build_right())
        splitter.setSizes([460, 900])
        self.setCentralWidget(splitter)

        self.statusBar().showMessage(f"已连接 {config.API_BASE}")
        self.refresh_pending()

        # 每 60 秒自动刷新待审核列表
        self.timer = QTimer(self)
        self.timer.timeout.connect(self.refresh_pending)
        self.timer.start(60000)

    # ---------------------------------------------------------- 内嵌大屏鉴权
    def _install_request_interceptor(self):
        """把 Authorization 头注入到本系统请求, 避免把 token 拼到 URL 中。"""
        if not HAS_WEB or QWebEngineUrlRequestInterceptor is None:
            return False
        try:
            self._interceptor = AuthHeaderInterceptor(lambda: self.api.token, self)
            QWebEngineProfile.defaultProfile().setUrlRequestInterceptor(self._interceptor)
            return True
        except Exception:
            self._interceptor = None
            return False

    # ---------------------------------------------------------- UI
    def build_left(self):
        panel = QWidget()
        layout = QVBoxLayout(panel)
        layout.setContentsMargins(12, 12, 6, 12)

        header = QHBoxLayout()
        title = QLabel("待审核公告")
        title.setFont(QFont("Microsoft YaHei", 14, QFont.Bold))
        header.addWidget(title)
        header.addStretch()
        refresh = QPushButton("刷新")
        refresh.setObjectName("ghost")
        refresh.clicked.connect(self.refresh_pending)
        header.addWidget(refresh)
        layout.addLayout(header)

        self.list_widget = QListWidget()
        self.list_widget.currentRowChanged.connect(self.show_detail)
        layout.addWidget(self.list_widget, 2)

        actions = QHBoxLayout()
        approve = QPushButton("审核通过")
        approve.clicked.connect(self.approve)
        reject = QPushButton("驳回")
        reject.setObjectName("danger")
        reject.clicked.connect(self.reject_notice)
        actions.addWidget(approve)
        actions.addWidget(reject)
        layout.addLayout(actions)

        self.detail = QTextBrowser()
        self.detail.setPlaceholderText("选择左侧公告查看详情")
        layout.addWidget(self.detail, 3)
        return panel

    def build_right(self):
        tabs = QTabWidget()

        # AI 解析预览
        ai_tab = QWidget()
        ai_layout = QVBoxLayout(ai_tab)

        form_row = QHBoxLayout()
        self.ai_title = QLineEdit()
        self.ai_title.setPlaceholderText("公告标题")
        form_row.addWidget(self.ai_title, 1)
        self.parse_btn = QPushButton("AI 解析")
        self.parse_btn.clicked.connect(self.run_ai_preview)
        form_row.addWidget(self.parse_btn)
        self.ai_status = QLabel("")
        self.ai_status.setStyleSheet("color:#7b8794;")
        form_row.addWidget(self.ai_status)
        ai_layout.addLayout(form_row)

        self.ai_content = QTextEdit()
        self.ai_content.setPlaceholderText("粘贴公告正文，点击“AI 解析”预览分类、摘要、截止时间、面向人群与重复检测结果")
        self.ai_content.setFixedHeight(120)
        ai_layout.addWidget(self.ai_content)

        self.ai_result = QTextBrowser()
        self.ai_result.setPlaceholderText("解析结果将显示在这里")
        ai_layout.addWidget(self.ai_result, 1)
        tabs.addTab(ai_tab, "AI 解析预览")

        # 内嵌大屏
        screen_tab = QWidget()
        screen_layout = QVBoxLayout(screen_tab)
        top = QHBoxLayout()
        tip = QLabel(f"大屏地址: {config.FRONTEND_URL}/#/dashboard")
        tip.setStyleSheet("color:#7b8794;")
        top.addWidget(tip)
        top.addStretch()
        reload_btn = QPushButton("重新加载")
        reload_btn.setObjectName("ghost")
        reload_btn.clicked.connect(self.reload_screen)
        top.addWidget(reload_btn)
        screen_layout.addLayout(top)

        if HAS_WEB:
            try:
                self.web = QWebEngineView()
                screen_layout.addWidget(self.web, 1)
            except Exception as e:  # QWebEngine 初始化失败时降级为文字提示
                self.web = None
                warn = QLabel(f"内嵌大屏初始化失败：{e}\n可先单独在浏览器打开 {config.FRONTEND_URL}")
                warn.setAlignment(Qt.AlignCenter)
                warn.setWordWrap(True)
                screen_layout.addWidget(warn, 1)
        else:
            self.web = None
            warn = QLabel("未安装 PyQtWebEngine，无法内嵌大屏。\n请执行: pip install PyQtWebEngine")
            warn.setAlignment(Qt.AlignCenter)
            screen_layout.addWidget(warn, 1)
        tabs.addTab(screen_tab, "可视化大屏")
        return tabs

    # ---------------------------------------------------------- 业务
    def refresh_pending(self):
        try:
            self.notices = self.api.pending()
            self.list_widget.clear()
            for n in self.notices:
                item = QListWidgetItem(f"[{n.get('category') or '未分类'}] {n.get('title')}")
                item.setData(Qt.UserRole, n)
                self.list_widget.addItem(item)
            if self.notices:
                self.list_widget.setCurrentRow(0)
            else:
                self.detail.setHtml("<p style='color:#7b8794'>当前没有待审核公告</p>")
            self.statusBar().showMessage(f"待审核 {len(self.notices)} 条 · {config.API_BASE}")
        except Exception as e:
            self.statusBar().showMessage(f"刷新失败: {e}")

    def current_notice(self):
        item = self.list_widget.currentItem()
        return item.data(Qt.UserRole) if item else None

    def show_detail(self, _row):
        n = self.current_notice()
        if not n:
            return
        deadline = n.get("deadline") or "未识别"
        self.detail.setHtml(f"""
            <h2 style='margin-bottom:6px'>{n.get('title')}</h2>
            <p style='color:#7b8794'>分类: {n.get('category') or '-'} ·
               AI 置信度: {round((n.get('aiConfidence') or 0) * 100, 1)}% ·
               重要度: {round((n.get('aiImportance') or 0) * 100)}%</p>
            <p><b>截止时间:</b> {deadline}<br/>
               <b>面向人群:</b> {n.get('targetAudience') or '未明确'}<br/>
               <b>标签:</b> {n.get('tags') or '-'}</p>
            <p><b>AI 摘要:</b> {n.get('summary') or '-'}</p>
            <hr/>
            <p style='line-height:1.8; white-space:pre-wrap'>{n.get('content')}</p>
        """)
        self.ai_title.setText(n.get("title") or "")
        self.ai_content.setPlainText(n.get("content") or "")
        # 传入当前公告 id, 避免该公告被判定为"与自己重复"
        self.run_ai_preview(silent=True, exclude_id=n.get("id"))

    def run_ai_preview(self, silent=False, exclude_id=None):
        title = self.ai_title.text().strip()
        content = self.ai_content.toPlainText().strip()
        if not title or not content:
            if not silent:
                QMessageBox.warning(self, "提示", "请先填写标题和正文")
            return
        if self._worker is not None and self._worker.isRunning():
            # 上一次解析未结束: 记录最新请求, 避免旧结果覆盖新公告
            self._pending_preview = (title, content, exclude_id, silent)
            self.ai_result.setHtml("<p style='color:#7b8794'>正在解析新公告...</p>")
            return
        self._start_ai(title, content, exclude_id, silent)

    def _start_ai(self, title, content, exclude_id, silent):
        self.parse_btn.setEnabled(False)
        self.ai_status.setText("解析中...")
        self._worker = AiPreviewWorker(self.api, title, content, exclude_id, self)
        self._worker.ok.connect(self.on_ai_result)
        self._worker.failed.connect(lambda msg: self.on_ai_failed(msg, silent))
        self._worker.start()

    def on_ai_result(self, ai):
        self.parse_btn.setEnabled(True)
        self.ai_status.setText("")
        if self._pending_preview:
            pending, self._pending_preview = self._pending_preview, None
            self._start_ai(*pending)
            return
        dup = ai.get("duplicateResult") or {}
        probs = "".join(
            f"<li>{k}: {round(v * 100, 1)}%</li>" for k, v in (ai.get("probabilities") or {}).items()
        )
        dup_html = ""
        if dup.get("isDuplicate"):
            dup_html = (f"<p style='color:#f56c6c'><b>疑似重复通知</b>：相似度 {dup.get('score')}，"
                        f"相似公告 ID {dup.get('similarId')}</p>")
        self.ai_result.setHtml(f"""
            <h3>AI 解析结果</h3>
            {dup_html}
            <p><b>分类:</b> {ai.get('category')}（{round((ai.get('confidence') or 0) * 100, 1)}%）<br/>
               <b>重要度:</b> {round((ai.get('importance') or 0) * 100)}%（{ai.get('importanceEngine')}）<br/>
               <b>截止时间:</b> {ai.get('deadline') or '未识别'}<br/>
               <b>面向人群:</b> {ai.get('audience')}<br/>
               <b>推理引擎:</b> {ai.get('engine')}</p>
            <p><b>摘要:</b> {ai.get('summary')}</p>
            <p><b>分类概率:</b></p><ul>{probs}</ul>
        """)

    def on_ai_failed(self, message, silent):
        self.parse_btn.setEnabled(True)
        self.ai_status.setText("解析失败")
        if self._pending_preview:
            pending, self._pending_preview = self._pending_preview, None
            self._start_ai(*pending)
            return
        if not silent:
            QMessageBox.warning(
                self, "AI 服务异常",
                f"{message}\n\n请确认：\n1. ai-service-python 已在 8000 端口启动\n2. 后端 8080 可访问\n3. 当前账号为发布员或管理员",
            )

    def approve(self):
        n = self.current_notice()
        if not n:
            return
        comment, ok = QInputDialog.getText(self, "审核通过", "审核意见（可选）:", text="内容规范，同意发布")
        if not ok:
            return
        try:
            self.api.approve(n["id"], comment or "同意发布")
            QMessageBox.information(self, "成功", "审核通过，已异步触发 AI 解析与推送任务")
            self.refresh_pending()
            self.reload_screen()
        except Exception as e:
            QMessageBox.critical(self, "操作失败", str(e))

    def reject_notice(self):
        n = self.current_notice()
        if not n:
            return
        reason, ok = QInputDialog.getText(self, "驳回公告", "请填写驳回原因:")
        if not ok or not reason.strip():
            return
        try:
            self.api.reject(n["id"], reason.strip())
            QMessageBox.information(self, "已驳回", "公告已驳回")
            self.refresh_pending()
        except Exception as e:
            QMessageBox.critical(self, "操作失败", str(e))

    def reload_screen(self):
        if not self.web:
            return
        if self._url_token_fallback:
            # 旧版 QtWebEngine 无法注入请求头, 退回一次性 URL 注入: 前端消费后立即从地址栏移除
            self.web.load(QUrl(f"{config.FRONTEND_URL}/#/dashboard?token={self.api.token}"))
        else:
            # token 通过 Authorization 请求头注入, URL 中不出现敏感信息
            self.web.load(QUrl(f"{config.FRONTEND_URL}/#/dashboard?embed=1"))

    def closeEvent(self, event):
        """等待后台 AI 线程结束, 避免 QThread 销毁告警。"""
        if self._worker is not None and self._worker.isRunning():
            self._worker.wait(2000)
        super().closeEvent(event)


def main():
    # QWebEngine 必须在 QApplication 创建前声明共享 OpenGL 上下文, 否则部分 Windows 环境会崩溃
    QCoreApplication.setAttribute(Qt.AA_ShareOpenGLContexts, True)
    app = QApplication(sys.argv)
    app.setStyleSheet(QSS)
    login = LoginDialog()
    if login.exec_() != QDialog.Accepted:
        return
    window = MainWindow(login.api, login.api.user)
    window.show()
    window.reload_screen()
    sys.exit(app.exec_())


if __name__ == "__main__":
    main()
