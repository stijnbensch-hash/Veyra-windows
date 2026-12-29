package com.veyra.windows.data.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretRevealRuleTest {
    @Test
    fun savedSecretStaysHiddenUntilClearedOrRetyped() {
        assertFalse(SecretRevealRule.canReveal(saved = "geheim", typedAnew = false))
        assertFalse(SecretRevealRule.afterChange("geheim", "geheim2", typedAnew = false))
        assertTrue(SecretRevealRule.afterChange("geheim", "", typedAnew = false))
        assertTrue(SecretRevealRule.afterChange("geheim", "g", typedAnew = false))
    }

    @Test
    fun newFieldCanAlwaysRevealWhatYouType() {
        assertTrue(SecretRevealRule.canReveal(saved = "", typedAnew = false))
        assertTrue(SecretRevealRule.canReveal(saved = "geheim", typedAnew = true))
    }
}
