package fr.piwi.moisson;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TorchflowerCropBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ce que Moisson sait des cultures de Minecraft : leur famille, quand elles sont mûres, quelle graine les
 * resème et où cliquer pour ça.
 */
final class Cultures {
	/** Cinq façons de récolter. */
	enum Famille {
		/** Casser, puis resemer sur le bloc du dessous : blé, carottes, pommes de terre, betteraves, verrues. */
		SEMIS,
		/** Casser, puis resemer sur le flanc du tronc de jungle. */
		CACAO,
		/** Casser au-dessus du premier bloc, qui repousse tout seul : canne à sucre, cactus, bambou. */
		TIGE,
		/** Casser le fruit, jamais la tige : melon, citrouille. */
		FRUIT,
		/** Clic droit, rien à casser : baies sucrées. */
		BAIES
	}

	private Cultures() {
	}

	/** La famille du bloc, null si ce n'est pas une culture que Moisson connaît. */
	static Famille famille(BlockState state) {
		Block b = state.getBlock();
		// La fleur-torche mûre se change d'elle-même en fleur : rien à récolter.
		if (b instanceof CropBlock && !(b instanceof TorchflowerCropBlock) || b instanceof NetherWartBlock) {
			return Famille.SEMIS;
		}
		if (b instanceof CocoaBlock) {
			return Famille.CACAO;
		}
		if (b instanceof SugarCaneBlock || b instanceof CactusBlock || b instanceof BambooStalkBlock) {
			return Famille.TIGE;
		}
		if (b == Blocks.MELON || b == Blocks.PUMPKIN) {
			return Famille.FRUIT;
		}
		if (b instanceof SweetBerryBushBlock) {
			return Famille.BAIES;
		}
		return null;
	}

	static boolean activee(Famille f, MoissonConfig c) {
		return switch (f) {
			case SEMIS -> c.semis;
			case CACAO -> c.cacao;
			case TIGE -> c.tiges;
			case FRUIT -> c.fruits;
			case BAIES -> c.baies;
		};
	}

	/** Prête à récolter. */
	static boolean mure(Level level, BlockPos pos, BlockState state, Famille f) {
		Block b = state.getBlock();
		return switch (f) {
			case SEMIS -> b instanceof CropBlock crop ? crop.isMaxAge(state) : state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
			case CACAO -> state.getValue(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE;
			// Le 2e bloc d'une colonne : on le casse, ce qui est au-dessus tombe avec, la base reste.
			case TIGE -> level.getBlockState(pos.below()).getBlock() == b && level.getBlockState(pos.below(2)).getBlock() != b;
			case FRUIT -> accrocheAUneTige(level, pos);
			case BAIES -> state.getValue(SweetBerryBushBlock.AGE) >= SweetBerryBushBlock.MAX_AGE;
		};
	}

	/** Une plante qui pousse encore et que la poudre d'os ferait grandir. */
	static boolean aEngraisser(BlockState state) {
		return state.getBlock() instanceof CropBlock crop && !(crop instanceof TorchflowerCropBlock) && !crop.isMaxAge(state);
	}

	/** Un melon ou une citrouille vers lequel pointe une tige accrochée. */
	private static boolean accrocheAUneTige(Level level, BlockPos pos) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockState voisin = level.getBlockState(pos.relative(d));
			if (voisin.getBlock() instanceof AttachedStemBlock && voisin.getValue(AttachedStemBlock.FACING) == d.getOpposite()) {
				return true;
			}
		}
		return false;
	}

	/** Ce qu'on resème à la place d'une plante mûre (âge 0, même orientation pour le cacao). */
	static BlockState jeunePlante(BlockState mure) {
		BlockState jeune = mure.getBlock().defaultBlockState();
		if (mure.getBlock() instanceof CocoaBlock) {
			jeune = jeune.setValue(HorizontalDirectionalBlock.FACING, mure.getValue(HorizontalDirectionalBlock.FACING));
		}
		return jeune;
	}

	/** La graine : graines de blé, carotte, pomme de terre, graines de betterave, verrue, fève de cacao. */
	static Item graine(BlockState plante) {
		return plante.getBlock().asItem();
	}

	/** Le bloc sur lequel on clique pour semer : la terre dessous, ou le tronc pour le cacao. */
	static BlockPos support(BlockPos pos, BlockState jeune) {
		if (jeune.getBlock() instanceof CocoaBlock) {
			return pos.relative(jeune.getValue(HorizontalDirectionalBlock.FACING));
		}
		return pos.below();
	}

	/**
	 * Le sol (ou le tronc) accepte-t-il encore cette plante ? Seulement le support : pas la lumière, que le
	 * client calcule en retard loin du joueur (une case bien éclairée paraît noire un moment).
	 */
	static boolean solOk(Level level, BlockPos pos, BlockState jeune) {
		BlockState support = level.getBlockState(support(pos, jeune));
		Block b = jeune.getBlock();
		if (b instanceof CocoaBlock) {
			return support.is(net.minecraft.tags.BlockTags.JUNGLE_LOGS);
		}
		if (b instanceof NetherWartBlock) {
			return support.getBlock() == Blocks.SOUL_SAND;
		}
		return support.getBlock() instanceof net.minecraft.world.level.block.FarmlandBlock;
	}

	/** La face du support sur laquelle on clique (celle qui touche la case à semer). */
	static Direction faceSupport(BlockState jeune) {
		if (jeune.getBlock() instanceof CocoaBlock) {
			return jeune.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
		}
		return Direction.UP;
	}
}
