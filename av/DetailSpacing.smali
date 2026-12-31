.class public final Ltv/orson/DetailSpacing;
.super Ljava/lang/Object;

# Shared by both rows on the detail screen. Identity is used to select the
# smaller text size without shrinking settings, keyboard or player controls.
.field public static final padding:Landroidx/compose/foundation/layout/PaddingValuesImpl;

.method static constructor <clinit>()V
    .locals 2
    const/high16 v0, 0x41500000    # 13 dp
    const/high16 v1, 0x41000000    # 8 dp
    invoke-static {v0, v1}, Landroidx/compose/foundation/layout/SpacerKt;->PaddingValues-YgX7TsA(FF)Landroidx/compose/foundation/layout/PaddingValuesImpl;
    move-result-object v0
    sput-object v0, Ltv/orson/DetailSpacing;->padding:Landroidx/compose/foundation/layout/PaddingValuesImpl;
    return-void
.end method
