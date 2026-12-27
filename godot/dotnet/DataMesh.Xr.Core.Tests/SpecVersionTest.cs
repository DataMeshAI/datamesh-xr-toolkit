// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using Xunit;

namespace DataMesh.Xr.Tests;

public class SpecVersionTest
{
    [Fact]
    public void SpecVersionIsOne() => Assert.Equal(1, SpecVersion.Current);
}
