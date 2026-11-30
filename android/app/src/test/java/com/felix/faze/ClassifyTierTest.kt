package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class ClassifyTierTest {
    @Test fun aPaidOnlyModelMovesOnToTheNextProviderInsteadOfRefusingTheKey() {
        val e = classify(403, """{"error":{"message":"This model is not available in your subscription tier."}}""", emptyMap())
        assertEquals("model", e.kind)
    }

    @Test fun paymentRequiredIsAModelProblemToo() {
        assertEquals("model", classify(402, """{"error":{"message":"Payment required"}}""", emptyMap()).kind)
    }

    @Test fun aBadKeyIsStillAnAuthProblem() {
        assertEquals("auth", classify(401, """{"error":{"message":"Invalid API key"}}""", emptyMap()).kind)
    }
}
