package cn.agri.web;
import java.util.Map;
public record ChatMessageEvent(Map<String,Object> message) {}
