package dev.silencebound.maxtech.storage.shim.models;

import com.google.gson.JsonObject;

/** 26.1's multipart {@code Condition}: when a part of a multipart block state applies. */
public interface Condition {
    JsonObject toJson();
}
