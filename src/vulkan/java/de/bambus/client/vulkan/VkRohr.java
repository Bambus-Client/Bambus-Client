package de.bambus.client.vulkan;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.LogicOp;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRDynamicRendering;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkGraphicsPipelineCreateInfo;
import org.lwjgl.vulkan.VkPipelineColorBlendAttachmentState;
import org.lwjgl.vulkan.VkPipelineColorBlendStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDepthStencilStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineDynamicStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineInputAssemblyStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineMultisampleStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRasterizationStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineRenderingCreateInfoKHR;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPipelineVertexInputStateCreateInfo;
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo;
import org.lwjgl.vulkan.VkVertexInputAttributeDescription;
import org.lwjgl.vulkan.VkVertexInputBindingDescription;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VkRohr implements CompiledRenderPipeline {

	final VkGeraet geraet;
	final RenderPipeline info;
	final VkShader.Bindung[] bindungen;
	final int[] texelFormate;
	final boolean braucheLeer;
	private final boolean jeAbschnitt, knapp;
	final long aufbau;
	private final List<VkShader.Eingang> eingaenge;
	private final long vertex, fragment;
	private final Map<List<Integer>, Long> fertig = new HashMap<>();
	private long letztes;
	private int[] letzteFarben;
	private boolean letzteTiefe;
	private final Mischung mischung;

	record Mischung(BlendFunction[] arten, int ausgaben, boolean beideSeiten) {
	}

	VkRohr(VkGeraet geraet, RenderPipeline info) {
		this.geraet = geraet;
		this.info = info;
		bindungen = null;
		texelFormate = null;
		eingaenge = List.of();
		braucheLeer = jeAbschnitt = knapp = false;
		aufbau = vertex = fragment = 0;
		mischung = null;
	}

	VkRohr(VkGeraet geraet, RenderPipeline info, VkShader.Paar paar, long vertex, long fragment) {
		this(geraet, info, paar, vertex, fragment, null);
	}

	VkRohr(VkGeraet geraet, RenderPipeline info, VkShader.Paar paar, long vertex, long fragment, Mischung mischung) {
		this.mischung = mischung;
		this.geraet = geraet;
		this.info = info;
		this.vertex = vertex;
		this.fragment = fragment;
		bindungen = paar.bindungen().toArray(new VkShader.Bindung[0]);
		texelFormate = new int[bindungen.length];
		for (RenderPipeline.UniformDescription u : info.getUniforms()) {
			int i = bindung(u.name());
			if (i >= 0 && u.textureFormat() != null) texelFormate[i] = VkTextur.format(u.textureFormat());
		}
		eingaenge = paar.eingaenge();
		boolean leer = false;
		for (VkShader.Eingang e : eingaenge) leer |= element(e.name()) == null && !e.jeAbschnitt() && !e.knapp();
		braucheLeer = leer;
		jeAbschnitt = eingaenge.stream().anyMatch(VkShader.Eingang::jeAbschnitt);
		knapp = eingaenge.stream().anyMatch(VkShader.Eingang::knapp);
		aufbau = geraet.aufbau(bindungen);
	}

	int bindung(String name) {
		for (int i = 0; i < bindungen.length; i++) if (bindungen[i].name().equals(name)) return i;
		return -1;
	}

	private VertexFormatElement element(String name) {
		VertexFormat f = info.getVertexFormat();
		int i = f.getElementAttributeNames().indexOf(name);
		return i < 0 ? null : f.getElements().get(i);
	}

	@Override
	public boolean isValid() {
		return vertex != 0;
	}

	long fuer(int[] farben, boolean tiefe) {
		if (letztes != 0 && tiefe == letzteTiefe && Arrays.equals(farben, letzteFarben)) return letztes;
		List<Integer> schluessel = new ArrayList<>();
		for (int f : farben) schluessel.add(f);
		schluessel.add(tiefe ? 1 : 0);
		Long da = fertig.get(schluessel);
		if (da == null) fertig.put(schluessel, da = baue(farben, tiefe));
		letzteFarben = farben;
		letzteTiefe = tiefe;
		return letztes = da;
	}

	private long baue(int[] farben, boolean tiefe) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			ByteBuffer main = stack.UTF8("main");
			VkPipelineShaderStageCreateInfo.Buffer stufen = VkPipelineShaderStageCreateInfo.calloc(2, stack);
			stufen.get(0).sType$Default().stage(VK10.VK_SHADER_STAGE_VERTEX_BIT).module(vertex).pName(main);
			stufen.get(1).sType$Default().stage(VK10.VK_SHADER_STAGE_FRAGMENT_BIT).module(fragment).pName(main);

			VkPipelineRasterizationStateCreateInfo raster = VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
					.polygonMode(info.getPolygonMode() == PolygonMode.WIREFRAME && geraet.kannLinien ? VK10.VK_POLYGON_MODE_LINE : VK10.VK_POLYGON_MODE_FILL)
					.cullMode(info.isCull() && (mischung == null || !mischung.beideSeiten) ? VK10.VK_CULL_MODE_BACK_BIT : VK10.VK_CULL_MODE_NONE)
					.frontFace(VK10.VK_FRONT_FACE_CLOCKWISE).lineWidth(1);
			if (info.getDepthBiasConstant() != 0 || info.getDepthBiasScaleFactor() != 0) {
				raster.depthBiasEnable(true).depthBiasConstantFactor(info.getDepthBiasConstant()).depthBiasSlopeFactor(info.getDepthBiasScaleFactor());
			}

			boolean pruefen = tiefe && info.getDepthTestFunction() != DepthTestFunction.NO_DEPTH_TEST;
			VkPipelineDepthStencilStateCreateInfo tiefenteil = VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
					.depthTestEnable(pruefen).depthWriteEnable(pruefen && info.isWriteDepth()).depthCompareOp(vergleich(info.getDepthTestFunction()));

			boolean logik = info.getColorLogic() == LogicOp.OR_REVERSE && geraet.kannLogik;
			VkPipelineColorBlendAttachmentState.Buffer teile = VkPipelineColorBlendAttachmentState.calloc(farben.length, stack);
			for (int i = 0; i < farben.length; i++) {
				if (mischung != null && i >= mischung.ausgaben) continue;
				BlendFunction art = mischung == null ? info.getBlendFunction().orElse(null) : mischung.arten[i];
				mische(teile.get(i), logik || !geraet.kannMischen(farben[i]) ? null : art);
			}
			VkPipelineColorBlendStateCreateInfo farbteil = VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default()
					.logicOpEnable(logik).logicOp(VK10.VK_LOGIC_OP_OR_REVERSE).pAttachments(teile);

			VkPipelineRenderingCreateInfoKHR ziel = VkPipelineRenderingCreateInfoKHR.calloc(stack)
					.sType(KHRDynamicRendering.VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO_KHR)
					.colorAttachmentCount(farben.length).pColorAttachmentFormats(stack.ints(farben))
					.depthAttachmentFormat(tiefe ? VK10.VK_FORMAT_D32_SFLOAT : VK10.VK_FORMAT_UNDEFINED);

			VkGraphicsPipelineCreateInfo.Buffer p = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default().pNext(ziel.address())
					.pStages(stufen).pVertexInputState(ecken(stack))
					.pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(form(info.getVertexFormatMode())))
					.pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
					.pRasterizationState(raster)
					.pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(VK10.VK_SAMPLE_COUNT_1_BIT))
					.pDepthStencilState(tiefenteil).pColorBlendState(farbteil)
					.pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
							.pDynamicStates(stack.ints(VK10.VK_DYNAMIC_STATE_VIEWPORT, VK10.VK_DYNAMIC_STATE_SCISSOR)))
					.layout(aufbau).basePipelineIndex(-1);
			LongBuffer r = stack.mallocLong(1);
			VkFehler.pruefe(VK10.vkCreateGraphicsPipelines(geraet.vk, geraet.zwischenspeicher, p, null, r), "Pipeline " + info.getLocation());
			return r.get(0);
		}
	}

	private void mische(VkPipelineColorBlendAttachmentState ziel, BlendFunction b) {
		ziel.colorWriteMask((info.isWriteColor() ? VK10.VK_COLOR_COMPONENT_R_BIT | VK10.VK_COLOR_COMPONENT_G_BIT | VK10.VK_COLOR_COMPONENT_B_BIT : 0)
				| (info.isWriteAlpha() ? VK10.VK_COLOR_COMPONENT_A_BIT : 0));
		if (b == null) return;
		ziel.blendEnable(true).srcColorBlendFactor(faktor(b.sourceColor())).dstColorBlendFactor(faktor(b.destColor()))
				.srcAlphaBlendFactor(faktor(b.sourceAlpha())).dstAlphaBlendFactor(faktor(b.destAlpha()))
				.colorBlendOp(VK10.VK_BLEND_OP_ADD).alphaBlendOp(VK10.VK_BLEND_OP_ADD);
	}

	private VkPipelineVertexInputStateCreateInfo ecken(MemoryStack stack) {
		VertexFormat f = info.getVertexFormat();
		VkPipelineVertexInputStateCreateInfo aus = VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default();
		if (eingaenge.isEmpty()) return aus;
		VkVertexInputBindingDescription.Buffer puffer = VkVertexInputBindingDescription.calloc(3, stack);
		puffer.get(0).binding(0).stride(knapp ? VkSeiten.KNAPP : f.getVertexSize()).inputRate(VK10.VK_VERTEX_INPUT_RATE_VERTEX);
		int n = 1;
		if (braucheLeer) puffer.get(n++).binding(1).stride(0).inputRate(VK10.VK_VERTEX_INPUT_RATE_VERTEX);
		if (jeAbschnitt) puffer.get(n++).binding(2).stride(VkGelaende.ABSCHNITT).inputRate(VK10.VK_VERTEX_INPUT_RATE_INSTANCE);
		puffer.limit(n);
		VkVertexInputAttributeDescription.Buffer teile = VkVertexInputAttributeDescription.calloc(eingaenge.size(), stack);
		for (int i = 0; i < eingaenge.size(); i++) {
			VkShader.Eingang e = eingaenge.get(i);
			VertexFormatElement el = element(e.name());
			teile.get(i).location(e.ort()).binding(e.jeAbschnitt() ? 2 : el == null && !e.knapp() ? 1 : 0).offset(el == null ? 0 : f.getOffset(el) + 4 * Math.max(0, e.teil()))
					.format(e.knapp() ? VK10.VK_FORMAT_R32G32B32A32_UINT : e.teil() >= 0 ? VK10.VK_FORMAT_R8G8B8A8_UINT : el == null ? e.ganz() ? VK10.VK_FORMAT_R32G32B32A32_SINT : VK10.VK_FORMAT_R32G32B32A32_SFLOAT : format(el));
		}
		return aus.pVertexBindingDescriptions(puffer).pVertexAttributeDescriptions(teile);
	}

	static VkShader.Feld feld(VertexFormat f, VertexFormatElement e) {
		boolean schief = e.type() == VertexFormatElement.Type.FLOAT && (f.getOffset(e) % 4 != 0 || f.getVertexSize() % 4 != 0);
		return new VkShader.Feld(ganzzahlig(e), schief ? e.count() : 0);
	}

	private static boolean ganzzahlig(VertexFormatElement e) {
		return e.type() != VertexFormatElement.Type.FLOAT && e.usage() != VertexFormatElement.Usage.NORMAL && e.usage() != VertexFormatElement.Usage.COLOR;
	}

	private static int format(VertexFormatElement e) {
		int n = e.count();
		boolean ganz = ganzzahlig(e);
		return switch (e.type()) {
			case FLOAT -> n == 1 ? VK10.VK_FORMAT_R32_SFLOAT : n == 2 ? VK10.VK_FORMAT_R32G32_SFLOAT
					: n == 3 ? VK10.VK_FORMAT_R32G32B32_SFLOAT : VK10.VK_FORMAT_R32G32B32A32_SFLOAT;
			case UBYTE -> n == 1 ? ganz ? VK10.VK_FORMAT_R8_UINT : VK10.VK_FORMAT_R8_UNORM : n == 2 ? ganz ? VK10.VK_FORMAT_R8G8_UINT : VK10.VK_FORMAT_R8G8_UNORM
					: ganz ? VK10.VK_FORMAT_R8G8B8A8_UINT : VK10.VK_FORMAT_R8G8B8A8_UNORM;
			case BYTE -> n == 1 ? ganz ? VK10.VK_FORMAT_R8_SINT : VK10.VK_FORMAT_R8_SNORM : n == 2 ? ganz ? VK10.VK_FORMAT_R8G8_SINT : VK10.VK_FORMAT_R8G8_SNORM
					: ganz ? VK10.VK_FORMAT_R8G8B8A8_SINT : VK10.VK_FORMAT_R8G8B8A8_SNORM;
			case USHORT -> n == 1 ? ganz ? VK10.VK_FORMAT_R16_UINT : VK10.VK_FORMAT_R16_UNORM : n == 2 ? ganz ? VK10.VK_FORMAT_R16G16_UINT : VK10.VK_FORMAT_R16G16_UNORM
					: ganz ? VK10.VK_FORMAT_R16G16B16A16_UINT : VK10.VK_FORMAT_R16G16B16A16_UNORM;
			case SHORT -> n == 1 ? ganz ? VK10.VK_FORMAT_R16_SINT : VK10.VK_FORMAT_R16_SNORM : n == 2 ? ganz ? VK10.VK_FORMAT_R16G16_SINT : VK10.VK_FORMAT_R16G16_SNORM
					: ganz ? VK10.VK_FORMAT_R16G16B16A16_SINT : VK10.VK_FORMAT_R16G16B16A16_SNORM;
			case UINT -> n == 1 ? VK10.VK_FORMAT_R32_UINT : n == 2 ? VK10.VK_FORMAT_R32G32_UINT : n == 3 ? VK10.VK_FORMAT_R32G32B32_UINT : VK10.VK_FORMAT_R32G32B32A32_UINT;
			case INT -> n == 1 ? VK10.VK_FORMAT_R32_SINT : n == 2 ? VK10.VK_FORMAT_R32G32_SINT : n == 3 ? VK10.VK_FORMAT_R32G32B32_SINT : VK10.VK_FORMAT_R32G32B32A32_SINT;
		};
	}

	private static int form(VertexFormat.Mode m) {
		return switch (m) {
			case LINES, TRIANGLES, QUADS -> VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
			case DEBUG_LINES -> VK10.VK_PRIMITIVE_TOPOLOGY_LINE_LIST;
			case DEBUG_LINE_STRIP -> VK10.VK_PRIMITIVE_TOPOLOGY_LINE_STRIP;
			case POINTS -> VK10.VK_PRIMITIVE_TOPOLOGY_POINT_LIST;
			case TRIANGLE_STRIP -> VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP;
			case TRIANGLE_FAN -> VK10.VK_PRIMITIVE_TOPOLOGY_TRIANGLE_FAN;
		};
	}

	private static int vergleich(DepthTestFunction f) {
		return switch (f) {
			case NO_DEPTH_TEST -> VK10.VK_COMPARE_OP_ALWAYS;
			case EQUAL_DEPTH_TEST -> VK10.VK_COMPARE_OP_EQUAL;
			case LEQUAL_DEPTH_TEST -> VK10.VK_COMPARE_OP_LESS_OR_EQUAL;
			case LESS_DEPTH_TEST -> VK10.VK_COMPARE_OP_LESS;
			case GREATER_DEPTH_TEST -> VK10.VK_COMPARE_OP_GREATER;
		};
	}

	private static int faktor(SourceFactor f) {
		return f == SourceFactor.SRC_ALPHA_SATURATE ? VK10.VK_BLEND_FACTOR_SRC_ALPHA_SATURATE : faktor(DestFactor.valueOf(f.name()));
	}

	private static int faktor(DestFactor f) {
		return switch (f) {
			case CONSTANT_ALPHA -> VK10.VK_BLEND_FACTOR_CONSTANT_ALPHA;
			case CONSTANT_COLOR -> VK10.VK_BLEND_FACTOR_CONSTANT_COLOR;
			case DST_ALPHA -> VK10.VK_BLEND_FACTOR_DST_ALPHA;
			case DST_COLOR -> VK10.VK_BLEND_FACTOR_DST_COLOR;
			case ONE -> VK10.VK_BLEND_FACTOR_ONE;
			case ONE_MINUS_CONSTANT_ALPHA -> VK10.VK_BLEND_FACTOR_ONE_MINUS_CONSTANT_ALPHA;
			case ONE_MINUS_CONSTANT_COLOR -> VK10.VK_BLEND_FACTOR_ONE_MINUS_CONSTANT_COLOR;
			case ONE_MINUS_DST_ALPHA -> VK10.VK_BLEND_FACTOR_ONE_MINUS_DST_ALPHA;
			case ONE_MINUS_DST_COLOR -> VK10.VK_BLEND_FACTOR_ONE_MINUS_DST_COLOR;
			case ONE_MINUS_SRC_ALPHA -> VK10.VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
			case ONE_MINUS_SRC_COLOR -> VK10.VK_BLEND_FACTOR_ONE_MINUS_SRC_COLOR;
			case SRC_ALPHA -> VK10.VK_BLEND_FACTOR_SRC_ALPHA;
			case SRC_COLOR -> VK10.VK_BLEND_FACTOR_SRC_COLOR;
			case ZERO -> VK10.VK_BLEND_FACTOR_ZERO;
		};
	}

	void schliesse() {
		if (vertex == 0) return;
		geraet.spaeter(() -> {
			for (long p : fertig.values()) VK10.vkDestroyPipeline(geraet.vk, p, null);
			VK10.vkDestroyShaderModule(geraet.vk, vertex, null);
			VK10.vkDestroyShaderModule(geraet.vk, fragment, null);
		});
	}
}
