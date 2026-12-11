package com.manarix.ledger.shared.api;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

public final class ProblemBodies {

    private ProblemBodies() {
    }

    public static ObjectNode create(
            JsonMapper mapper,
            int status,
            String code,
            String title,
            String detail,
            String correlationId) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", "about:blank");
        node.put("title", title);
        node.put("status", status);
        node.put("detail", detail);
        node.put("code", code);
        node.put("correlationId", correlationId);
        return node;
    }
}
