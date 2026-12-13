package com.hatch.connector.meta;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;

// The template part of a template message, as Meta's API takes it: which template, in which language, and a text
// parameter for each variable, in order. A template without variables goes without components.
public record MetaTemplateMessage(String name, Language language, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Component> components) {

    public static MetaTemplateMessage of(String name, String language, List<String> headerValues, List<String> bodyValues) {
        List<Component> components = new ArrayList<>();
        if (headerValues != null && !headerValues.isEmpty()) components.add(Component.of("header", headerValues));
        if (bodyValues != null && !bodyValues.isEmpty()) components.add(Component.of("body", bodyValues));
        return new MetaTemplateMessage(name, new Language(language), components);
    }

    public record Language(String code) {
    }

    public record Component(String type, List<Parameter> parameters) {

        static Component of(String type, List<String> values) {
            List<Parameter> parameters = new ArrayList<>();
            for (String value : values) parameters.add(new Parameter("text", value));
            return new Component(type, parameters);
        }
    }

    public record Parameter(String type, String text) {
    }
}
