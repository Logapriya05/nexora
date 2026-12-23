package com.nexora.storefront.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProductSpecificationsTest {

    @Test
    void escapesLikeWildcardsSoUserInputIsLiteral() {
        assertThat(ProductSpecifications.escapeLike("50%_off")).isEqualTo("50\\%\\_off");
    }

    @Test
    void escapesTheEscapeCharacterItself() {
        assertThat(ProductSpecifications.escapeLike("a\\b")).isEqualTo("a\\\\b");
    }

    @Test
    void leavesOrdinaryTextUnchanged() {
        assertThat(ProductSpecifications.escapeLike("novatek x2")).isEqualTo("novatek x2");
    }
}
