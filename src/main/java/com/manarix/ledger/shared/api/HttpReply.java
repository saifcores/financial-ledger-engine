package com.manarix.ledger.shared.api;

import tools.jackson.databind.JsonNode;

public record HttpReply(int status, JsonNode body) {
}
