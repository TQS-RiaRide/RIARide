package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidEntityTest {

  private static final class TestEntity extends UuidEntity {

    TestEntity() {
      super();
    }

    TestEntity(UUID id) {
      super(id);
    }
  }

  @Test
  void assignsIdAndStartsNewUntilMarkedNotNew() {
    var id = UUID.randomUUID();
    var entity = new TestEntity(id);

    assertThat(entity.getId()).isEqualTo(id);
    assertThat(entity.isNew()).isTrue();

    entity.markNotNew();

    assertThat(entity.isNew()).isFalse();
  }

  @Test
  void noArgConstructorCreatesEmptyEntity() {
    var entity = new TestEntity();

    assertThat(entity.getId()).isNull();
    assertThat(entity.isNew()).isFalse();
  }
}
