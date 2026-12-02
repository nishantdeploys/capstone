package io.skillverge.gateway.controller;

import io.skillverge.gateway.service.GatewayService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/gw/v1/sessions/{sessionId}")
public class ProtocolProxyController {

    private final GatewayService gatewayService;

    public ProtocolProxyController(GatewayService gatewayService) {
        this.gatewayService = gatewayService;
    }

    @RequestMapping("/**")
    public ResponseEntity<Object> proxy(
        @PathVariable String sessionId,
        HttpServletRequest request,
        @RequestBody(required = false) String body
    ) {
        String prefix = "/gw/v1/sessions/" + sessionId;
        String uri = request.getRequestURI();
        String subPath = uri.startsWith(prefix) ? uri.substring(prefix.length()) : uri;
        if (subPath.isEmpty()) {
            subPath = "/";
        }

        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, request.getHeader(name));
        }

        return gatewayService.proxyRequest(sessionId, request.getMethod(), subPath, headers, body, null);
    }
}
