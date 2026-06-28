"""
EICS 自定义 Action — Rasa SDK 3.x
所有业务操作统一 HTTP 调用 Java 后端
Rasa 禁止直接操作数据库/Redis/向量库，只做对话流程管控
"""
import logging
import os
import re
from typing import Any, Text, Dict, List, Optional

import requests
from rasa_sdk import Action, Tracker, FormValidationAction
from rasa_sdk.executor import CollectingDispatcher
from rasa_sdk.events import SlotSet
from rasa_sdk.types import DomainDict

logger = logging.getLogger(__name__)

# Java 后端地址 — 本地默认 localhost，Docker 通过环境变量覆盖
JAVA_BACKEND_URL = os.environ.get(
    "JAVA_BACKEND_URL",
    "http://localhost:8080/api/v1"
)


class ValidateTicketForm(FormValidationAction):
    """工单表单槽位提取 —— entity 优先，失败用原文兜底（只作用于当前槽位）"""

    def name(self) -> Text:
        return "validate_ticket_form"

    async def extract_fault_description(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: DomainDict
    ) -> Dict[Text, Any]:
        """故障描述 —— 自由文本，只在表单请求此槽位时提取"""
        if tracker.get_slot("requested_slot") != "fault_description":
            return {}
        text = tracker.latest_message.get("text", "")
        return {"fault_description": text}

    async def extract_issue_type(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: DomainDict
    ) -> Dict[Text, Any]:
        """问题类型 —— 按钮点击（/xxx）或实体提取，只在表单请求此槽位时生效"""
        if tracker.get_slot("requested_slot") != "issue_type":
            return {}
        for e in tracker.latest_message.get("entities", []):
            if e.get("entity") == "issue_type":
                return {"issue_type": e.get("value")}
        text = tracker.latest_message.get("text", "")
        if text:
            return {"issue_type": text}
        return {}

    async def extract_phone(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: DomainDict
    ) -> Dict[Text, Any]:
        """手机号 —— 正则校验，只在表单请求此槽位时生效"""
        if tracker.get_slot("requested_slot") != "phone":
            return {}
        for e in tracker.latest_message.get("entities", []):
            if e.get("entity") == "phone":
                raw = e.get("value")
                if raw and re.match(r"^1[3-9]\d{9}$", str(raw)):
                    return {"phone": str(raw)}

        # 2. 正则兜底
        text = tracker.latest_message.get("text", "")
        match = re.search(r"1[3-9]\d{9}", text) if text else None
        if match:
            return {"phone": match.group()}

        # 3. 无效 → 仅在表单已追问过手机号时才报错，避免激活消息触发误报
        if tracker.get_slot("requested_slot") == "phone":
            dispatcher.utter_message(response="utter_invalid_phone")
        return {"phone": None}


class ActionSearchKnowledge(Action):
    """知识库 RAG 问答 — 调用 Java RAG 接口"""

    def name(self) -> Text:
        return "action_search_knowledge"

    def run(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: Dict[Text, Any]
    ) -> List[Dict[Text, Any]]:
        user_message = tracker.latest_message.get("text", "")

        try:
            resp = requests.post(
                f"{JAVA_BACKEND_URL}/rag/chat",
                json={"question": user_message, "session_id": tracker.sender_id},
                timeout=30,
            )
            if resp.status_code == 200:
                data = resp.json().get("data", {})
                answer = data.get("answer", "")
                sources = data.get("sources", [])

                if answer:
                    source_text = ""
                    if sources:
                        source_text = "\n\n📎 参考来源：\n" + "\n".join(
                            f"  • {s.get('title', '未知文档')}" for s in sources[:3]
                        )
                    dispatcher.utter_message(text=answer + source_text)
                else:
                    dispatcher.utter_message(
                        text="抱歉，我没有找到相关答案。正在为您转接人工坐席..."
                    )
                    return [SlotSet("transfer_reason", "no_answer")]
            else:
                logger.error(f"RAG 接口返回异常: {resp.status_code}")
                dispatcher.utter_message(text="系统繁忙，请稍后重试或输入「转人工」联系坐席。")
        except requests.exceptions.RequestException as e:
            logger.error(f"调用 RAG 接口失败: {e}")
            dispatcher.utter_message(text="抱歉，当前服务暂时不可用，请稍后重试。")

        return []


class ActionCreateOrder(Action):
    """创建工单 — 从表单槽位组装参数，调用 Java 工单接口"""

    def name(self) -> Text:
        return "action_create_order"

    def run(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: Dict[Text, Any]
    ) -> List[Dict[Text, Any]]:
        phone = tracker.get_slot("phone")
        fault_description = tracker.get_slot("fault_description")
        device_id = tracker.get_slot("device_id")
        issue_type = tracker.get_slot("issue_type")

        try:
            resp = requests.post(
                f"{JAVA_BACKEND_URL}/order/create",
                json={
                    "session_id": tracker.sender_id,
                    "phone": phone or "",
                    "fault_description": fault_description or "",
                    "device_id": device_id or "",
                    "issue_type": issue_type or "",
                },
                timeout=30,
            )
            if resp.status_code == 200:
                data = resp.json().get("data", {})
                order_id = data.get("order_id", "未知")
                dispatcher.utter_message(
                    text=f"您的工单已提交成功！\n工单编号：{order_id}\n请保持手机畅通，我们的工作人员会尽快联系您。"
                )
            else:
                logger.error(f"创建工单失败: {resp.status_code}")
                dispatcher.utter_message(text="工单提交失败，请稍后重试或联系人工坐席。")
        except requests.exceptions.RequestException as e:
            logger.error(f"调用创建工单接口失败: {e}")
            dispatcher.utter_message(text="工单服务暂时不可用，请稍后重试。")

        return []


class ActionTransferHuman(Action):
    """转人工坐席 — 调用 Java 转人工接口"""

    def name(self) -> Text:
        return "action_transfer_human"

    def run(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: Dict[Text, Any]
    ) -> List[Dict[Text, Any]]:
        try:
            resp = requests.post(
                f"{JAVA_BACKEND_URL}/agent/transfer",
                json={"session_id": tracker.sender_id},
                timeout=30,
            )
            if resp.status_code == 200:
                dispatcher.utter_message(text="正在为您转接人工坐席，请稍候...")
            else:
                dispatcher.utter_message(
                    text="当前人工坐席繁忙，请稍后重试或留言，我们会尽快回复您。"
                )
        except requests.exceptions.RequestException as e:
            logger.error(f"转人工接口调用失败: {e}")
            dispatcher.utter_message(text="转接人工服务暂时不可用，请稍后重试。")

        return []


class ActionDefaultFallback(Action):
    """兜底 Action — 无法识别意图时触发"""

    def name(self) -> Text:
        return "action_default_fallback"

    def run(
        self, dispatcher: CollectingDispatcher, tracker: Tracker, domain: Dict[Text, Any]
    ) -> List[Dict[Text, Any]]:
        dispatcher.utter_message(
            text="抱歉，我没有理解您的意思。您可以：\n"
                 "1. 换个方式描述您的问题\n"
                 "2. 输入「转人工」联系在线坐席\n"
                 "3. 拨打客服热线获取帮助"
        )
        return []
