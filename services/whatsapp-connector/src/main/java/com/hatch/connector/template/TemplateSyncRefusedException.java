package com.hatch.connector.template;

import com.hatch.connector.meta.MetaRejectedException;

// Meta refused to list a business account's templates, most often because the stored access token has expired
public class TemplateSyncRefusedException extends RuntimeException {

    TemplateSyncRefusedException(String wabaId, MetaRejectedException refused) {
        super("Meta refused to list the templates of WhatsApp Business Account " + wabaId + ": " + refused.getMessage(), refused);
    }
}
