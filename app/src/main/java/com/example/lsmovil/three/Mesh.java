package com.example.lsmovil.three;

import com.google.android.filament.Engine;
import com.google.android.filament.IndexBuffer;
import com.google.android.filament.MorphTargetBuffer;
import com.google.android.filament.VertexBuffer;
import com.google.android.filament.VertexBuffer.AttributeType;
import com.google.android.filament.VertexBuffer.VertexAttribute;

/** A mesh in the memory of the GPU. */
final class Mesh {
    final VertexBuffer vertices;
    final IndexBuffer indices;
    final MorphTargetBuffer morphs;
    final int morphCount;

    Mesh(Engine e, PartData d) {
        vertices = new VertexBuffer.Builder().vertexCount(d.vertices).bufferCount(5)
                .attribute(VertexAttribute.POSITION, 0, AttributeType.FLOAT3)
                .attribute(VertexAttribute.TANGENTS, 1, AttributeType.SHORT4).normalized(VertexAttribute.TANGENTS)
                .attribute(VertexAttribute.COLOR, 2, AttributeType.UBYTE4).normalized(VertexAttribute.COLOR)
                .attribute(VertexAttribute.BONE_INDICES, 3, AttributeType.UBYTE4)
                .attribute(VertexAttribute.BONE_WEIGHTS, 4, AttributeType.UBYTE4)
                .normalized(VertexAttribute.BONE_WEIGHTS)
                .build(e);
        vertices.setBufferAt(e, 0, d.positions);
        vertices.setBufferAt(e, 1, d.tangents);
        vertices.setBufferAt(e, 2, d.masks);
        vertices.setBufferAt(e, 3, d.bones);
        vertices.setBufferAt(e, 4, d.weights);
        indices = new IndexBuffer.Builder().indexCount(d.indices)
                .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(e);
        indices.setBuffer(e, d.triangles);
        morphCount = d.morphs.length;
        if (morphCount > 0) {
            morphs = new MorphTargetBuffer.Builder().vertexCount(d.vertices).count(morphCount)
                    .withPositions(true).withTangents(true).build(e);
            for (int i = 0; i < morphCount; i++) {
                morphs.setPositionsAt(e, i, d.morphs[i], d.vertices);
                morphs.setTangentsAt(e, i, d.morphTangents[i], d.vertices);
            }
        } else {
            morphs = null;
        }
    }

    void destroy(Engine e) {
        e.destroyVertexBuffer(vertices);
        e.destroyIndexBuffer(indices);
        if (morphs != null) {
            e.destroyMorphTargetBuffer(morphs);
        }
    }
}
