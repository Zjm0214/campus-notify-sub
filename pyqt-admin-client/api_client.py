"""后端接口封装: 登录、待审核列表、审核、AI 预览。"""
import requests

import config


class ApiClient:
    def __init__(self):
        self.token = ""
        self.user = {}

    def _headers(self):
        return {"Authorization": f"Bearer {self.token}"} if self.token else {}

    def _request(self, method, path, **kwargs):
        url = f"{config.API_BASE}{path}"
        try:
            resp = requests.request(method, url, headers=self._headers(), timeout=10, **kwargs)
        except requests.exceptions.ConnectTimeout:
            raise RuntimeError(f"连接超时：{config.API_BASE}\n请确认后端 8080 端口已启动")
        except requests.exceptions.ConnectionError:
            raise RuntimeError(f"无法连接后端：{config.API_BASE}\n请先启动 SpringBoot 服务")
        except requests.exceptions.RequestException as e:
            raise RuntimeError(f"请求失败：{e}")

        try:
            body = resp.json()
        except ValueError:
            raise RuntimeError(f"服务返回了非 JSON 响应（HTTP {resp.status_code}），请检查后端日志")

        if isinstance(body, dict) and body.get("code") not in (None, 200):
            raise RuntimeError(body.get("message") or f"请求失败（HTTP {resp.status_code}）")
        if resp.status_code >= 400:
            raise RuntimeError(f"请求失败（HTTP {resp.status_code}）")
        return body.get("data") if isinstance(body, dict) else body

    def login(self, username, password):
        data = self._request("POST", "/auth/login", json={"username": username, "password": password})
        self.token = data["token"]
        self.user = data["user"]
        return data

    def pending(self):
        return self._request("GET", "/notices/pending") or []

    def detail(self, notice_id):
        return self._request("GET", f"/notices/{notice_id}")

    def approve(self, notice_id, comment="同意发布"):
        return self._request("POST", f"/notices/{notice_id}/approve", json={"comment": comment})

    def reject(self, notice_id, comment):
        return self._request("POST", f"/notices/{notice_id}/reject", json={"comment": comment})

    def ai_preview(self, title, content):
        return self._request("POST", "/ai/preview", json={"title": title, "content": content})

    def duplicate(self, title, content, exclude_id=None):
        return self._request("POST", "/ai/duplicate",
                             json={"title": title, "content": content, "excludeId": exclude_id})
